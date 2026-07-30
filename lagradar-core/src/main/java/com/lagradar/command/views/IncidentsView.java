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
package com.lagradar.command.views;

import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.Reason;
import com.lagradar.incident.Incident;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import com.lagradar.text.Texts;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Past lag, so an admin can answer "did this happen before" and "what changed". */
public final class IncidentsView {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(ZoneId.systemDefault());

    private IncidentsView() {
        throw new AssertionError("No instances.");
    }

    public static LrText renderList(
            List<Incident> incidents, java.util.Optional<Incident> current, long nowMillis) {
        List<LrText> lines = new ArrayList<>(12);
        lines.add(Views.title("Incidents"));

        // The incident happening right now is the one an admin most wants to see,
        // and omitting it made this screen claim nothing was wrong mid-incident.
        current.ifPresent(incident -> {
            lines.add(LrText.concat(
                    LrText.of("  " + incident.reference() + " ", LrColor.AQUA),
                    LrText.of("IN PROGRESS", Palette.forSeverity(incident.peakSeverity())).bold(),
                    LrText.of("  " + incident.peakSeverity().displayName(),
                            Palette.forSeverity(incident.peakSeverity())),
                    LrText.of("  for " + Texts.durationText(incident.duration(nowMillis)), LrColor.GRAY),
                    LrText.of(String.format(Locale.ROOT, "  %.0fms peak", incident.msptPeak()),
                            LrColor.DARK_GRAY)));
            lines.add(LrText.empty());
        });

        if (incidents.isEmpty() && current.isEmpty()) {
            lines.add(Views.nothingToShow("No incidents recorded. That is good news."));
            return LrText.lines(lines);
        }

        for (Incident incident : incidents) {
            lines.add(LrText.concat(
                    LrText.of("  " + incident.reference() + " ", LrColor.AQUA)
                            .runOnClick("/lagradar incidents " + incident.id())
                            .hover("Show full detail"),
                    LrText.of(TIME.format(Instant.ofEpochMilli(incident.startedAtMillis())), LrColor.GRAY),
                    LrText.of("  " + incident.peakSeverity().displayName(),
                            Palette.forSeverity(incident.peakSeverity())),
                    LrText.of("  for " + Texts.durationText(incident.duration(nowMillis)), LrColor.GRAY),
                    LrText.of(String.format(Locale.ROOT, "  %.0fms peak", incident.msptPeak()),
                            LrColor.DARK_GRAY)));
        }

        lines.add(Views.hint("Click an incident for the conditions recorded at the time."));
        return LrText.lines(lines);
    }

    public static LrText renderDetail(Incident incident, long nowMillis) {
        List<LrText> lines = new ArrayList<>(16);
        lines.add(Views.title("Incident " + incident.reference()));

        lines.add(LrText.concat(
                LrText.of("  Started ", LrColor.GRAY),
                LrText.of(TIME.format(Instant.ofEpochMilli(incident.startedAtMillis())), LrColor.WHITE),
                LrText.of("   Lasted ", LrColor.GRAY),
                LrText.of(Texts.durationText(incident.duration(nowMillis)), LrColor.WHITE),
                LrText.of("   Peak ", LrColor.GRAY),
                LrText.of(incident.peakSeverity().displayName(),
                        Palette.forSeverity(incident.peakSeverity()))));

        lines.add(LrText.concat(
                LrText.of("  MSPT ", LrColor.GRAY),
                LrText.of(String.format(Locale.ROOT, "mean %.1fms  p95 %.1fms  peak %.0fms",
                        incident.msptMean(), incident.msptP95(), incident.msptPeak()), LrColor.WHITE),
                LrText.of("   TPS low ", LrColor.GRAY),
                LrText.of(Texts.decimalText(incident.tpsMin()), Palette.forTps(incident.tpsMin()))));

        if (!incident.conditionsAtOnset().isEmpty()) {
            lines.add(LrText.empty());
            lines.add(LrText.of("  Conditions when it started", LrColor.GRAY));
            for (Map.Entry<String, String> entry : incident.conditionsAtOnset().entrySet()) {
                lines.add(LrText.concat(
                        LrText.of("    " + entry.getKey() + ": ", LrColor.DARK_GRAY),
                        LrText.of(entry.getValue(), LrColor.WHITE)));
            }
        }

        if (!incident.triggers().isEmpty()) {
            lines.add(LrText.empty());
            lines.add(LrText.of("  What was detected", LrColor.GRAY));
            for (String trigger : incident.triggers()) {
                lines.add(LrText.of("    " + trigger, LrColor.WHITE));
            }
        }

        lines.add(LrText.empty());
        if (incident.contributors().isEmpty()) {
            lines.add(Views.nothingToShow("No suspicious areas were recorded during this incident."));
        } else {
            lines.add(LrText.of("  Suspicious at the time", LrColor.GRAY));
            for (Contributor contributor : incident.contributors()) {
                lines.add(LrText.concat(
                        LrText.of("    " + contributor.title(),
                                Palette.forConfidence(contributor.confidence())),
                        LrText.of("  (" + contributor.confidenceLabel() + ")", LrColor.DARK_GRAY)));
                for (Reason reason : contributor.reasons()) {
                    lines.add(Views.reason(reason));
                }
            }
        }

        return LrText.lines(lines);
    }
}
