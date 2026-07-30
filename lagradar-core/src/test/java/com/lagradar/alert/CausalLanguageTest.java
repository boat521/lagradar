package com.lagradar.alert;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.alert.AlertMessage.AlertKind;
import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorRanker;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.EvidenceGrade;
import com.lagradar.hotspot.Hotspot;
import com.lagradar.hotspot.RankingInputs;
import com.lagradar.hotspot.Reason;
import com.lagradar.hotspot.ReasonBuilder;
import com.lagradar.incident.Incident;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Enforces the product's language discipline across every generated surface.
 *
 * <p>Lag Radar is allowed to say an area is suspicious, that something was measured,
 * and that two things happened at the same time. It is never allowed to say one thing
 * caused another, because it does not and cannot know that. A single careless string
 * would undermine the distinction the whole hotspot design is built on, and a
 * reviewer will not catch it by eye, so it is enforced here.
 */
class CausalLanguageTest {

    /**
     * Phrases that assert causation.
     *
     * <p>{@code "due to"} and {@code "because"} are included deliberately even though
     * they read naturally, precisely because they read naturally: they are the ones
     * most likely to slip in.
     */
    private static final String[] FORBIDDEN = {
        "caused by", "is causing", "causes the", "responsible for", "is the problem",
        "due to", "to blame", "culprit", "the reason for", "because of the",
    };

    private static final LagRadarConfig CONFIG = LagRadarConfig.defaults();
    private static final WorldRef WORLD = new WorldRef("world", "overworld");

    private static Hotspot hotspot(CategoryCounts counts, List<Reason> reasons) {
        return new Hotspot(WORLD, new ChunkKey(-26, 73), 2,
                List.of(new ChunkKey(-26, 73), new ChunkKey(-25, 73),
                        new ChunkKey(-26, 74), new ChunkKey(-25, 74)), 9000.0, counts, reasons);
    }

    private static CategoryCounts busyChunk() {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(EntityCategory.ITEM, 3412);
        counts.addEntities(EntityCategory.VILLAGER, 64);
        counts.addEntities(EntityCategory.MINECART, 40);
        counts.addBlockEntities(BlockEntityCategory.HOPPER, 240);
        return counts;
    }

    private static Incident incident() {
        return new Incident(7, 0L, 0L, Severity.LAGGING, 78.4, 130.0, 96.0, 14.2, 15.5,
                List.of("Sustained high tick time"), Map.of("Players", "24"), List.of());
    }

    /** Every surface that renders text about hotspots or contributors. */
    static Stream<Arguments> allGeneratedText() {
        List<Arguments> surfaces = new ArrayList<>();
        ReasonBuilder reasonBuilder = new ReasonBuilder(CONFIG);
        AlertComposer composer = new AlertComposer(CONFIG);

        // Reason text, across growing, static, and pattern-heavy areas.
        for (boolean grewNearOnset : new boolean[] {true, false}) {
            for (double previous : new double[] {0.0, 400.0, 9000.0}) {
                List<Reason> reasons =
                        reasonBuilder.build(hotspot(busyChunk(), List.of()), previous, grewNearOnset, 80.0);
                for (Reason reason : reasons) {
                    surfaces.add(Arguments.of(
                            "reason(grew=" + grewNearOnset + ",prev=" + previous + ")", reason.text()));
                }
            }
        }

        // Evidence grade labels and their hover explanations.
        for (EvidenceGrade grade : EvidenceGrade.values()) {
            surfaces.add(Arguments.of("grade.label", grade.label()));
            surfaces.add(Arguments.of("grade.explanation", grade.explanation()));
        }

        // Contributor titles and reasons, for every ranker path.
        ContributorRanker ranker = new ContributorRanker(CONFIG);
        List<RankingInputs> scenarios = List.of(
                new RankingInputs(List.of(hotspot(busyChunk(),
                        List.of(Reason.correlated("This area grew 8.5x shortly before performance degraded")))),
                        com.lagradar.census.CensusResult.empty(), true, 0.4, 0.01, 0.0, 0, 20),
                new RankingInputs(List.of(), com.lagradar.census.CensusResult.empty(),
                        true, 0.94, 0.28, 0.0, 0, 20),
                new RankingInputs(List.of(), com.lagradar.census.CensusResult.empty(),
                        true, 0.4, 0.01, 250.0, 40, 60),
                new RankingInputs(List.of(), com.lagradar.census.CensusResult.empty(),
                        true, 0.4, 0.01, 0.0, 0, 20),
                RankingInputs.healthy());

        for (RankingInputs inputs : scenarios) {
            for (Contributor contributor : ranker.rank(inputs)) {
                surfaces.add(Arguments.of("contributor.title", contributor.title()));
                surfaces.add(Arguments.of("contributor.confidenceLabel", contributor.confidenceLabel()));
                for (Reason reason : contributor.reasons()) {
                    surfaces.add(Arguments.of("contributor.reason", reason.text()));
                }
            }
        }

        // Rendered alerts, including the no-evidence and resolution paths.
        List<Contributor> withEvidence = List.of(Contributor.spatial(
                hotspot(busyChunk(),
                        List.of(Reason.correlated("This area grew 8.5x shortly before performance degraded"))),
                0.82));
        List<Contributor> noEvidence = List.of(Contributor.of(ContributorType.UNKNOWN,
                "No clear contributor identified", 0.0,
                List.of(Reason.knownPattern("A JVM profiler will show which code is spending the time"))));

        for (AlertKind kind : AlertKind.values()) {
            surfaces.add(Arguments.of("alert(" + kind + ",evidence)",
                    composer.compose(incident(), withEvidence, kind, 130_000L).plainSummary()));
            surfaces.add(Arguments.of("alert(" + kind + ",no-evidence)",
                    composer.compose(incident(), noEvidence, kind, 130_000L).plainSummary()));
        }

        // Category display names, which appear inside generated reason text.
        for (EntityCategory category : EntityCategory.values()) {
            surfaces.add(Arguments.of("entityCategory", category.displayName()));
        }
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            surfaces.add(Arguments.of("blockEntityCategory", category.displayName()));
        }

        return surfaces.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGeneratedText")
    void generatedTextNeverClaimsCausation(String surface, String rendered) {
        String lower = rendered.toLowerCase(Locale.ROOT);
        for (String phrase : FORBIDDEN) {
            assertFalse(lower.contains(phrase),
                    surface + " asserts causation with \"" + phrase + "\":\n" + rendered);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGeneratedText")
    void generatedTextNeverCallsAnAreaTheCause(String surface, String rendered) {
        String lower = rendered.toLowerCase(Locale.ROOT);
        assertFalse(lower.contains("this is why") || lower.contains("that is why"),
                surface + " claims to explain the cause outright:\n" + rendered);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGeneratedText")
    void temporalClaimsAreHedged(String surface, String rendered) {
        String lower = rendered.toLowerCase(Locale.ROOT);
        if (!lower.contains("grew") || !lower.contains("degrad")) {
            return;
        }
        // Growth alongside a slowdown is the most tempting place to overclaim, so
        // the wording must stay explicitly temporal rather than explanatory.
        assertTrue(lower.contains("before") || lower.contains("alongside") || lower.contains("while"),
                surface + " links growth to degradation without temporal framing:\n" + rendered);
    }
}
