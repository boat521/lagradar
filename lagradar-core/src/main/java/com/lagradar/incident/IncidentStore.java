/*
 * Copyright 2026 the Lag Radar authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lagradar.incident;

import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.EvidenceGrade;
import com.lagradar.hotspot.Reason;
import com.lagradar.json.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads and writes incident history.
 *
 * <p>Two properties are non-negotiable:
 *
 * <ul>
 *   <li><b>Atomic writes.</b> Written to a temporary file and moved into place, so a
 *       crash mid-write leaves the previous history intact rather than a truncated
 *       file.
 *   <li><b>A damaged file never blocks startup.</b> Every read failure degrades to an
 *       empty history with a warning. Losing lag history is a minor annoyance;
 *       preventing a server from booting because of it would be unforgivable.
 * </ul>
 */
public final class IncidentStore {

    private final Path file;
    private final java.util.function.Consumer<String> warn;

    public IncidentStore(Path file) {
        this(file, message -> { });
    }

    public IncidentStore(Path file, java.util.function.Consumer<String> warn) {
        this.file = file;
        this.warn = warn;
    }

    public void save(List<Incident> incidents) {
        Json.Arr array = Json.array();
        for (Incident incident : incidents) {
            array.add(toJson(incident));
        }
        String content = Json.write(Json.object()
                .put("version", 1)
                .put("incidents", array));

        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            warn.accept("Could not save incident history: " + e.getMessage());
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // Nothing useful to do; the stale temp file is harmless.
            }
        }
    }

    /** @return stored incidents, or an empty list if the file is missing or damaged */
    public List<Incident> load() {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            Map<String, Object> root = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
            Object incidents = root.get("incidents");
            if (!(incidents instanceof List<?> list)) {
                return List.of();
            }
            List<Incident> out = new ArrayList<>(list.size());
            for (Object element : list) {
                if (element instanceof Map<?, ?> map) {
                    fromJson(map).ifPresent(out::add);
                }
            }
            return List.copyOf(out);
        } catch (IOException | RuntimeException e) {
            // A corrupt history file must never stop a server from starting.
            warn.accept("Incident history could not be read and has been ignored: " + e.getMessage());
            return List.of();
        }
    }

    private static Json.Obj toJson(Incident incident) {
        Json.Arr triggers = Json.array();
        incident.triggers().forEach(triggers::add);

        Json.Obj conditions = Json.object();
        incident.conditionsAtOnset().forEach(conditions::put);

        Json.Arr contributors = Json.array();
        for (Contributor contributor : incident.contributors()) {
            Json.Arr reasons = Json.array();
            for (Reason reason : contributor.reasons()) {
                reasons.add(Json.object()
                        .put("grade", reason.grade().name())
                        .put("text", reason.text()));
            }
            contributors.add(Json.object()
                    .put("type", contributor.type().name())
                    .put("title", contributor.title())
                    .put("confidence", contributor.confidence())
                    .put("reasons", reasons));
        }

        return Json.object()
                .put("id", incident.id())
                .put("startedAt", incident.startedAtMillis())
                .put("endedAt", incident.endedAtMillis())
                .put("peakSeverity", incident.peakSeverity().name())
                .put("msptMean", incident.msptMean())
                .put("msptPeak", incident.msptPeak())
                .put("msptP95", incident.msptP95())
                .put("tpsMin", incident.tpsMin())
                .put("tpsMean", incident.tpsMean())
                .put("triggers", triggers)
                .put("conditionsAtOnset", conditions)
                .put("contributors", contributors);
    }

    private static Optional<Incident> fromJson(Map<?, ?> map) {
        try {
            List<String> triggers = new ArrayList<>();
            if (map.get("triggers") instanceof List<?> list) {
                list.forEach(element -> triggers.add(String.valueOf(element)));
            }

            Map<String, String> conditions = new LinkedHashMap<>();
            if (map.get("conditionsAtOnset") instanceof Map<?, ?> raw) {
                raw.forEach((key, value) -> conditions.put(String.valueOf(key), String.valueOf(value)));
            }

            List<Contributor> contributors = new ArrayList<>();
            if (map.get("contributors") instanceof List<?> list) {
                for (Object element : list) {
                    if (element instanceof Map<?, ?> contributorMap) {
                        contributors.add(contributorFromJson(contributorMap));
                    }
                }
            }

            return Optional.of(new Incident(
                    (int) number(map, "id"),
                    (long) number(map, "startedAt"),
                    (long) number(map, "endedAt"),
                    Severity.valueOf(string(map, "peakSeverity", "WARN")),
                    number(map, "msptMean"),
                    number(map, "msptPeak"),
                    number(map, "msptP95"),
                    number(map, "tpsMin"),
                    number(map, "tpsMean"),
                    triggers,
                    conditions,
                    contributors));
        } catch (RuntimeException e) {
            // Skip one unreadable record rather than discarding the whole history.
            return Optional.empty();
        }
    }

    private static Contributor contributorFromJson(Map<?, ?> map) {
        List<Reason> reasons = new ArrayList<>();
        if (map.get("reasons") instanceof List<?> list) {
            for (Object element : list) {
                if (element instanceof Map<?, ?> reasonMap) {
                    reasons.add(new Reason(
                            EvidenceGrade.valueOf(string(reasonMap, "grade", "OBSERVED")),
                            string(reasonMap, "text", "")));
                }
            }
        }
        return Contributor.of(
                ContributorType.valueOf(string(map, "type", "UNKNOWN")),
                string(map, "title", ""),
                number(map, "confidence"),
                reasons);
    }

    private static double number(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value instanceof Number n ? n.doubleValue() : 0.0;
    }

    /** Reads a string from a wildcard map, falling back rather than throwing. */
    private static String string(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : String.valueOf(value);
    }
}
