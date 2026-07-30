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

import com.lagradar.LagRadar;
import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.census.WorldCensus;
import com.lagradar.detect.Finding;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.Reason;
import com.lagradar.incident.Incident;
import com.lagradar.stats.WindowStats;
import com.lagradar.text.Texts;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Renders a report as Markdown, for pasting into Discord, GitHub, or a support ticket.
 *
 * <p>Written for the person on the other end, who has no access to the server and
 * needs enough context to form an opinion. That includes an explicit section on what
 * the report does <em>not</em> establish, because a stranger reading a ranked list of
 * suspicious areas will otherwise reasonably assume Lag Radar is asserting a cause.
 */
public final class MarkdownReportWriter {

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private final Redactor redactor;

    public MarkdownReportWriter(Redactor redactor) {
        this.redactor = redactor;
    }

    public String write(Report report) {
        StringBuilder out = new StringBuilder(4096);

        header(out, report);
        platform(out, report);
        performance(out, report);
        memory(out, report);
        worlds(out, report);
        suspiciousAreas(out, report);
        activeFindings(out, report);
        recentIncidents(out, report);
        overhead(out, report);
        limitations(out, report);

        return redactor.scrub(out.toString());
    }

    private void header(StringBuilder out, Report report) {
        out.append("# ").append(LagRadar.NAME).append(" diagnostic report\n\n");
        out.append("_").append(LagRadar.TAGLINE).append("_\n\n");
        out.append("| | |\n|---|---|\n");
        out.append("| Report ID | `").append(report.reportId()).append("` |\n");
        out.append("| Generated | ").append(TIMESTAMP.format(Instant.ofEpochMilli(
                report.generatedAtMillis()))).append(" |\n");
        out.append("| Lag Radar | ").append(report.lagRadarVersion()).append(" |\n");
        out.append("| Overall status | **").append(report.severity().displayName()).append("** |\n\n");
    }

    private void platform(StringBuilder out, Report report) {
        var platform = report.platform();
        out.append("## Platform\n\n");
        out.append("| | |\n|---|---|\n");
        out.append("| Server | ").append(platform.brand()).append(' ')
                .append(platform.platformVersion()).append(" |\n");
        out.append("| Minecraft | ").append(platform.minecraftVersion()).append(" |\n");
        out.append("| Java | ").append(platform.javaVersion()).append(" |\n");
        out.append("| OS | ").append(platform.osName()).append(' ')
                .append(platform.osArch()).append(" |\n");
        out.append("| CPUs | ").append(platform.cpuCount()).append(" |\n");
        out.append("| Uptime | ").append(Texts.durationText(
                Duration.ofMillis(platform.uptimeMillis()))).append(" |\n\n");

        if (!platform.jvmFlags().isEmpty()) {
            out.append("**JVM flags**\n\n```\n");
            platform.jvmFlags().forEach(flag -> out.append(flag).append('\n'));
            out.append("```\n\n");
        }

        if (!platform.installedExtensions().isEmpty()) {
            out.append("**Installed plugins/mods** (").append(platform.installedExtensions().size())
                    .append(")\n\n```\n");
            platform.installedExtensions().forEach(name -> out.append(name).append('\n'));
            out.append("```\n\n");
        }
    }

    private void performance(StringBuilder out, Report report) {
        out.append("## Performance\n\n");
        out.append("| Window | Mean MSPT | p95 | p99 | Worst tick | TPS |\n");
        out.append("|---|---|---|---|---|---|\n");
        windowRow(out, "1 minute", report.window1m());
        windowRow(out, "5 minutes", report.window5m());
        windowRow(out, "15 minutes", report.window15m());
        out.append("\n");
        out.append("_A tick has 50ms of budget. Mean MSPT below 50 means the server is keeping up._\n\n");
    }

    private static void windowRow(StringBuilder out, String label, WindowStats stats) {
        if (!stats.hasData()) {
            out.append("| ").append(label).append(" | _no data yet_ | | | | |\n");
            return;
        }
        out.append(String.format(Locale.ROOT,
                "| %s | %.1fms | %.1fms | %.1fms | %.0fms | %.2f |%n",
                label, stats.meanMspt(), stats.p95(), stats.p99(), stats.maxMspt(), stats.tps()));
    }

    private void memory(StringBuilder out, Report report) {
        out.append("## Memory\n\n");
        if (report.health() == null) {
            out.append("_No memory samples yet._\n\n");
            return;
        }
        long usedMb = report.health().heapUsed() / (1024 * 1024);
        long maxMb = report.health().heapMax() / (1024 * 1024);
        out.append("| | |\n|---|---|\n");
        out.append("| Heap used | ").append(usedMb).append(" MB of ").append(maxMb)
                .append(" MB (").append(Texts.percentText(report.health().heapFraction())).append(") |\n");
        out.append("| GC time | ").append(Texts.percentText(report.gcTimeFraction()))
                .append(" of wall clock |\n");
        out.append("| Collections | ").append(Texts.numberText(report.health().gcCount())).append(" |\n\n");
    }

    private void worlds(StringBuilder out, Report report) {
        out.append("## Worlds\n\n");
        if (!report.census().hasData()) {
            out.append("_No census has completed yet._\n\n");
            return;
        }

        out.append("| World | Chunks | Entities | Block entities |\n|---|---|---|---|\n");
        for (WorldCensus world : report.census().allWorlds()) {
            out.append("| ").append(world.world().name())
                    .append(" | ").append(Texts.numberText(world.chunksScanned()))
                    .append(" | ").append(Texts.numberText(world.counts().totalEntities()))
                    .append(" | ").append(Texts.numberText(world.counts().totalBlockEntities()))
                    .append(" |\n");
        }
        out.append('\n');

        CategoryCounts totals = report.census().totals();
        out.append("**Entity breakdown**\n\n| Category | Count |\n|---|---|\n");
        for (EntityCategory category : EntityCategory.values()) {
            if (totals.of(category) > 0) {
                out.append("| ").append(category.displayName())
                        .append(" | ").append(Texts.numberText(totals.of(category))).append(" |\n");
            }
        }
        out.append('\n');

        out.append("**Block entity breakdown**\n\n| Category | Count |\n|---|---|\n");
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            if (totals.of(category) > 0) {
                out.append("| ").append(category.displayName())
                        .append(" | ").append(Texts.numberText(totals.of(category))).append(" |\n");
            }
        }
        out.append('\n');
    }

    private void suspiciousAreas(StringBuilder out, Report report) {
        out.append("## Suspicious areas and contributors\n\n");

        if (report.contributors().isEmpty()
                || report.contributors().get(0).type() == ContributorType.UNKNOWN) {
            out.append("Nothing in the world stands out strongly enough to name.\n\n");
            if (!report.contributors().isEmpty()) {
                for (Reason reason : report.contributors().get(0).reasons()) {
                    out.append("- ").append(reason.text())
                            .append(" _[").append(reason.grade().label()).append("]_\n");
                }
                out.append('\n');
            }
            return;
        }

        int rank = 1;
        for (Contributor contributor : report.contributors()) {
            out.append("### ").append(rank++).append(". ").append(contributor.title()).append("\n\n");
            out.append("**").append(contributor.confidenceLabel()).append("** (")
                    .append(String.format(Locale.ROOT, "%.0f%%", contributor.confidence() * 100.0))
                    .append(" confidence)\n\n");

            for (Reason reason : contributor.reasons()) {
                out.append("- ").append(reason.text())
                        .append(" _[").append(reason.grade().label()).append("]_\n");
            }

            contributor.hotspot().ifPresent(hotspot -> out.append("\nInspect with `")
                    .append(hotspot.inspectCommand()).append("`\n"));
            out.append('\n');
        }
    }

    private void activeFindings(StringBuilder out, Report report) {
        out.append("## Active findings\n\n");
        if (report.findings().isEmpty()) {
            out.append("_None. No detector is currently reporting a problem._\n\n");
            return;
        }
        for (Finding finding : report.findings()) {
            out.append("- **").append(finding.severity().displayName()).append("** — ")
                    .append(finding.headline()).append('\n');
            for (Map.Entry<String, String> fact : finding.facts().entrySet()) {
                out.append("  - ").append(fact.getKey()).append(": ").append(fact.getValue()).append('\n');
            }
        }
        out.append('\n');
    }

    private void recentIncidents(StringBuilder out, Report report) {
        out.append("## Recent incidents\n\n");
        if (report.recentIncidents().isEmpty()) {
            out.append("_No incidents recorded._\n\n");
            return;
        }

        out.append("| ID | Started | Duration | Peak severity | Mean MSPT | Min TPS |\n");
        out.append("|---|---|---|---|---|---|\n");
        for (Incident incident : report.recentIncidents()) {
            out.append(String.format(Locale.ROOT, "| %s | %s | %s | %s | %.1fms | %.1f |%n",
                    incident.reference(),
                    TIMESTAMP.format(Instant.ofEpochMilli(incident.startedAtMillis())),
                    Texts.durationText(incident.duration(report.generatedAtMillis())),
                    incident.peakSeverity().displayName(),
                    incident.msptMean(),
                    incident.tpsMin()));
        }
        out.append('\n');
    }

    private void overhead(StringBuilder out, Report report) {
        out.append("## Lag Radar overhead\n\n");
        out.append(String.format(Locale.ROOT,
                "Measured cost of Lag Radar itself: **%.3f ms per tick**", report.selfCostMillisPerTick()));
        if (report.window1m().hasData() && report.window1m().meanMspt() > 0) {
            out.append(String.format(Locale.ROOT, " (%.2f%% of current tick time)",
                    report.selfCostMillisPerTick() / report.window1m().meanMspt() * 100.0));
        }
        out.append(".\n\n");
    }

    /**
     * The section that keeps the rest of the report honest.
     *
     * <p>A stranger reading a ranked list of suspicious areas will otherwise assume a
     * cause is being asserted. Stating the limits explicitly costs a paragraph and
     * prevents a whole category of wasted effort.
     */
    private void limitations(StringBuilder out, Report report) {
        out.append("## What this does not prove\n\n");
        out.append("Lag Radar observes the server from the outside. It measures what is present "
                + "and when things changed. It does not measure which code is spending time, "
                + "so nothing above should be read as a proven cause.\n\n");
        out.append("- **Observed** items are direct measurements and are reliable.\n");
        out.append("- **Correlated** items happened at the same time as the slowdown. "
                + "That is worth investigating but is not proof.\n");
        out.append("- **Known pattern** items are general knowledge about what tends to be "
                + "expensive, not a measurement of this server.\n\n");
        out.append("A large entity count does not by itself establish that those entities are "
                + "responsible. Established builds are frequently harmless. If nothing here "
                + "explains the problem, a JVM profiler such as Spark will show which code is "
                + "actually spending the time.\n\n");
        out.append("_").append(redactor.notice()).append("_\n");
    }
}
