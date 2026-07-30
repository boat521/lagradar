package com.lagradar.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.CategoryCounts;
import com.lagradar.census.CensusResult;
import com.lagradar.census.EntityCategory;
import com.lagradar.census.TopChunks;
import com.lagradar.census.WorldCensus;
import com.lagradar.detect.Finding;
import com.lagradar.detect.FindingType;
import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.Hotspot;
import com.lagradar.hotspot.Reason;
import com.lagradar.incident.Incident;
import com.lagradar.json.Json;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.PlatformInfo;
import com.lagradar.platform.WorldRef;
import com.lagradar.stats.HealthSample;
import com.lagradar.stats.WindowStats;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReportTest {

    private static final WorldRef WORLD = new WorldRef("world", "overworld");

    private static WindowStats stats(double mspt) {
        return new WindowStats(60, 1200, mspt, mspt, mspt * 1.3, mspt * 1.8, mspt * 2.5,
                WindowStats.tpsFromMspt(mspt), 0);
    }

    private static Report sampleReport(List<Contributor> contributors) {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(EntityCategory.ITEM, 3412);
        counts.addEntities(EntityCategory.VILLAGER, 64);

        Map<WorldRef, WorldCensus> worlds = new LinkedHashMap<>();
        worlds.put(WORLD, new WorldCensus(WORLD, counts, new TopChunks(8), 5400, 4000.0, 12.0));

        return new Report(
                "LR-20260729-1200",
                1_785_000_000_000L,
                "1.0.0",
                new PlatformInfo("Paper", "26.2.build.87", "26.2", "25.0.4", "Linux", "amd64", 8,
                        7_200_000L, List.of("-Xmx8G", "-XX:+UseG1GC"),
                        List.of("LagRadar 1.0.0", "WorldEdit 7.3.0")),
                Severity.LAGGING,
                stats(78.4), stats(52.0), stats(31.0),
                new HealthSample(0L, 24, 7_400_000_000L, 8_000_000_000L, 1200, 340_000,
                        5400, 3, 18_400, 4_200),
                0.22,
                new CensusResult(worlds, 5400, 0L, 12.0),
                contributors,
                List.of(Finding.of(FindingType.SUSTAINED_HIGH_MSPT, Severity.LAGGING, 0L)
                        .headline("Tick time has averaged 78.4ms over the last minute")
                        .fact("Mean MSPT", 78.4, "ms")
                        .build()),
                List.of(new Incident(7, 0L, 130_000L, Severity.LAGGING, 78.4, 130.0, 96.0, 14.2, 15.5,
                        List.of("Sustained high tick time"), Map.of("Players", "24"), List.of())),
                Map.of("Players", "24"),
                0.042,
                true);
    }

    private static Contributor growingFarm() {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(EntityCategory.ITEM, 3412);
        Hotspot hotspot = new Hotspot(WORLD, new ChunkKey(-26, 73), 2,
                List.of(new ChunkKey(-26, 73), new ChunkKey(-25, 73),
                        new ChunkKey(-26, 74), new ChunkKey(-25, 74)), 9000.0, counts,
                List.of(Reason.observed("3,412 items across 4 chunks"),
                        Reason.correlated("This area grew 8.5x shortly before performance degraded")));
        return Contributor.spatial(hotspot, 0.82);
    }

    private static Contributor unknown() {
        return Contributor.of(ContributorType.UNKNOWN, "No clear contributor identified", 0.0,
                List.of(Reason.knownPattern("A JVM profiler such as Spark will show which code "
                        + "is spending the time")));
    }

    // ------------------------------------------------------------------ redaction

    @Test
    void removesIpAddresses() {
        assertFalse(new Redactor(true).scrub("player joined from 192.168.1.44")
                .contains("192.168.1.44"));
    }

    @Test
    void removesHomeDirectoryPaths() {
        String out = new Redactor(true).scrub("/home/mcserver/live/world and C:\\Users\\bob\\server");
        assertFalse(out.contains("mcserver"), out);
        assertFalse(out.contains("bob"), out);
    }

    @Test
    void removesSuppliedPlayerNames() {
        assertFalse(new Redactor(true, List.of("Notch")).scrub("Notch joined").contains("Notch"));
    }

    @Test
    void keepsTheTechnicalDetailThatMakesReportsUseful() {
        // Redaction that gutted the report would defeat its purpose entirely.
        String out = new Redactor(true).scrub("Paper 26.2 / Java 25.0.4 / -Xmx8G / world_nether");
        assertTrue(out.contains("26.2"));
        assertTrue(out.contains("-Xmx8G"));
        assertTrue(out.contains("world_nether"));
    }

    @Test
    void versionNumbersAreNotMistakenForIpAddresses() {
        assertTrue(new Redactor(true).scrub("version 1.21.11").contains("1.21.11"),
                "a three-part version must survive redaction");
    }

    @Test
    void disabledRedactorPassesEverythingThrough() {
        assertTrue(new Redactor(false).scrub("192.168.1.44").contains("192.168.1.44"));
    }

    // ------------------------------------------------------------------- markdown

    @Test
    void containsEverySectionSomeoneNeedsToDiagnoseRemotely() {
        String markdown = new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm())));

        for (String section : new String[] {
            "Lag Radar diagnostic report", "## Platform", "## Performance", "## Memory",
            "## Worlds", "## Suspicious areas", "## Active findings", "## Recent incidents",
            "## Lag Radar overhead", "## What this does not prove"}) {
            assertTrue(markdown.contains(section), "missing section: " + section);
        }
    }

    @Test
    void statesItsOwnLimitsExplicitly() {
        // Anyone reading this remotely will otherwise assume a ranked list of
        // suspicious areas is an assertion of cause.
        String markdown = new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm()))).toLowerCase(Locale.ROOT);

        assertTrue(markdown.contains("does not prove"));
        assertTrue(markdown.contains("not proof"));
        assertTrue(markdown.contains("does not by itself establish"));
    }

    @Test
    void everyReasonShowsItsEvidenceGrade() {
        String markdown = new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm())));
        assertTrue(markdown.contains("_[Observed]_"));
        assertTrue(markdown.contains("_[Correlated]_"));
    }

    @Test
    void isPasteableIntoDiscordWithoutBrokenFormatting() {
        String markdown = new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm())));
        assertEquals(0, (markdown.split("```", -1).length - 1) % 2,
                "every code fence must be closed");
    }

    @Test
    void reportsItsOwnOverheadSoTheClaimCanBeAudited() {
        assertTrue(new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm()))).contains("0.042"));
    }

    @Test
    void theUnknownVerdictIsRenderedHonestly() {
        String markdown = new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(unknown())));
        assertTrue(markdown.contains("Nothing in the world stands out"));
        assertTrue(markdown.toLowerCase(Locale.ROOT).contains("profiler"));
    }

    @Test
    void redactionNoticeTellsTheReaderWhatIsMissing() {
        assertTrue(new MarkdownReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm()))).contains("have been removed"));
        assertTrue(new MarkdownReportWriter(new Redactor(false))
                .write(sampleReport(List.of(growingFarm()))).contains("Redaction is disabled"));
    }

    // ----------------------------------------------------------------------- json

    @Test
    void jsonIsValidAndParsesBack() {
        String json = new JsonReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm())));
        Map<String, Object> parsed = Json.parseObject(json);

        assertEquals("LR-20260729-1200", parsed.get("reportId"));
        assertEquals("LAGGING", parsed.get("severity"));
    }

    @Test
    void jsonPreservesEvidenceGrades() {
        // Downstream tooling that lost the grades could present correlation as
        // certainty, which is precisely what the grades exist to prevent.
        String json = new JsonReportWriter(new Redactor(true))
                .write(sampleReport(List.of(growingFarm())));
        assertTrue(json.contains("\"CORRELATED\""));
        assertTrue(json.contains("\"gradeLabel\""));
        assertTrue(json.contains("\"limitations\""));
    }

    @Test
    void jsonAndMarkdownAgreeOnSeverity() {
        Report report = sampleReport(List.of(growingFarm()));
        assertTrue(new MarkdownReportWriter(new Redactor(true)).write(report).contains("Lagging"));
        assertTrue(new JsonReportWriter(new Redactor(true)).write(report).contains("LAGGING"));
    }

    @Test
    void jsonIsRedactedToo() {
        Report report = sampleReport(List.of(growingFarm()));
        String json = new JsonReportWriter(new Redactor(true, List.of("SomePlayer"))).write(report);
        assertFalse(json.contains("SomePlayer"));
    }
}
