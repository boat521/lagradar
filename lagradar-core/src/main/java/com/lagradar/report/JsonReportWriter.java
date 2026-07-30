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
package com.lagradar.report;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.census.WorldCensus;
import com.lagradar.detect.Finding;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.Reason;
import com.lagradar.incident.Incident;
import com.lagradar.json.Json;
import com.lagradar.stats.WindowStats;

/**
 * Renders a report as JSON, for hosts and tooling that want to consume it directly.
 *
 * <p>Deliberately mirrors the Markdown structure, including the evidence grades. A
 * machine-readable form that dropped the grades would let downstream tooling present
 * correlation as certainty, which is exactly the failure mode the grades exist to
 * prevent.
 */
public final class JsonReportWriter {

    private final Redactor redactor;

    public JsonReportWriter(Redactor redactor) {
        this.redactor = redactor;
    }

    public String write(Report report) {
        Json.Obj root = Json.object()
                .put("reportId", report.reportId())
                .put("generatedAt", report.generatedAtMillis())
                .put("lagRadarVersion", report.lagRadarVersion())
                .put("severity", report.severity().name())
                .put("redacted", report.redacted())
                .put("platform", platform(report))
                .put("performance", performance(report))
                .put("memory", memory(report))
                .put("worlds", worlds(report))
                .put("contributors", contributors(report))
                .put("findings", findings(report))
                .put("recentIncidents", incidents(report))
                .put("selfCostMillisPerTick", report.selfCostMillisPerTick())
                .put("limitations", limitations());

        return redactor.scrub(Json.write(root));
    }

    private Json.Obj platform(Report report) {
        var platform = report.platform();
        Json.Arr flags = Json.array();
        platform.jvmFlags().forEach(flags::add);
        Json.Arr extensions = Json.array();
        platform.installedExtensions().forEach(extensions::add);

        return Json.object()
                .put("brand", platform.brand())
                .put("platformVersion", platform.platformVersion())
                .put("minecraftVersion", platform.minecraftVersion())
                .put("javaVersion", platform.javaVersion())
                .put("os", platform.osName() + " " + platform.osArch())
                .put("cpuCount", platform.cpuCount())
                .put("uptimeMillis", platform.uptimeMillis())
                .put("jvmFlags", flags)
                .put("installedExtensions", extensions);
    }

    private Json.Obj performance(Report report) {
        return Json.object()
                .put("window1m", window(report.window1m()))
                .put("window5m", window(report.window5m()))
                .put("window15m", window(report.window15m()));
    }

    private static Json.Obj window(WindowStats stats) {
        return Json.object()
                .put("seconds", stats.seconds())
                .put("ticks", stats.tickCount())
                .put("meanMspt", stats.meanMspt())
                .put("p50", stats.p50())
                .put("p95", stats.p95())
                .put("p99", stats.p99())
                .put("maxMspt", stats.maxMspt())
                .put("tps", stats.tps());
    }

    private Json.Obj memory(Report report) {
        if (report.health() == null) {
            return Json.object();
        }
        return Json.object()
                .put("heapUsed", report.health().heapUsed())
                .put("heapMax", report.health().heapMax())
                .put("heapFraction", report.health().heapFraction())
                .put("gcTimeFraction", report.gcTimeFraction())
                .put("gcCount", report.health().gcCount());
    }

    private Json.Arr worlds(Report report) {
        Json.Arr worlds = Json.array();
        for (WorldCensus world : report.census().allWorlds()) {
            CategoryCounts counts = world.counts();
            Json.Obj entities = Json.object();
            for (EntityCategory category : EntityCategory.values()) {
                entities.put(category.configKey(), counts.of(category));
            }
            Json.Obj blockEntities = Json.object();
            for (BlockEntityCategory category : BlockEntityCategory.values()) {
                blockEntities.put(category.configKey(), counts.of(category));
            }
            worlds.add(Json.object()
                    .put("name", world.world().name())
                    .put("dimension", world.world().dimensionType())
                    .put("loadedChunks", world.chunksScanned())
                    .put("totalEntities", counts.totalEntities())
                    .put("totalBlockEntities", counts.totalBlockEntities())
                    .put("entities", entities)
                    .put("blockEntities", blockEntities));
        }
        return worlds;
    }

    private Json.Arr contributors(Report report) {
        Json.Arr contributors = Json.array();
        for (Contributor contributor : report.contributors()) {
            Json.Arr reasons = Json.array();
            for (Reason reason : contributor.reasons()) {
                reasons.add(Json.object()
                        .put("grade", reason.grade().name())
                        .put("gradeLabel", reason.grade().label())
                        .put("text", reason.text()));
            }
            Json.Obj entry = Json.object()
                    .put("type", contributor.type().name())
                    .put("title", contributor.title())
                    .put("confidence", contributor.confidence())
                    .put("confidenceLabel", contributor.confidenceLabel())
                    .put("reasons", reasons);

            contributor.hotspot().ifPresent(hotspot -> entry
                    .put("world", hotspot.world().name())
                    .put("blockX", hotspot.blockX())
                    .put("blockZ", hotspot.blockZ())
                    .put("chunkSpan", hotspot.chunkSpan())
                    .put("chunkCount", hotspot.chunkCount()));

            contributors.add(entry);
        }
        return contributors;
    }

    private Json.Arr findings(Report report) {
        Json.Arr findings = Json.array();
        for (Finding finding : report.findings()) {
            Json.Obj facts = Json.object();
            finding.facts().forEach(facts::put);
            findings.add(Json.object()
                    .put("type", finding.type().name())
                    .put("severity", finding.severity().name())
                    .put("startedAt", finding.startedAtMillis())
                    .put("headline", finding.headline())
                    .put("facts", facts));
        }
        return findings;
    }

    private Json.Arr incidents(Report report) {
        Json.Arr incidents = Json.array();
        for (Incident incident : report.recentIncidents()) {
            Json.Arr triggers = Json.array();
            incident.triggers().forEach(triggers::add);
            incidents.add(Json.object()
                    .put("id", incident.id())
                    .put("startedAt", incident.startedAtMillis())
                    .put("endedAt", incident.endedAtMillis())
                    .put("durationSeconds", incident.duration(report.generatedAtMillis()).toSeconds())
                    .put("peakSeverity", incident.peakSeverity().name())
                    .put("msptMean", incident.msptMean())
                    .put("msptPeak", incident.msptPeak())
                    .put("tpsMin", incident.tpsMin())
                    .put("triggers", triggers));
        }
        return incidents;
    }

    private static Json.Obj limitations() {
        return Json.object()
                .put("summary", "Lag Radar observes the server from the outside. It does not "
                        + "measure which code is spending time, so nothing here is a proven cause.")
                .put("OBSERVED", "A direct measurement. Reliable.")
                .put("CORRELATED", "Happened at the same time as the slowdown. Worth investigating, "
                        + "not proof.")
                .put("KNOWN_PATTERN", "General knowledge about what tends to be expensive, not a "
                        + "measurement of this server.");
    }
}
