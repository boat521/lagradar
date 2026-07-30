package com.lagradar.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.EntityCategory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Every path through the loader must end with a usable configuration. A typo in
 * config.yml preventing a server from booting would be a worse problem than
 * anything Lag Radar was installed to find.
 */
class ConfigLoaderTest {

    private static LagRadarConfig write(Path dir, String yaml, List<String> warnings) throws Exception {
        Path file = dir.resolve("config.yml");
        Files.writeString(file, yaml);
        return ConfigLoader.load(file, warnings::add);
    }

    @Test
    void missingFileYieldsDefaultsAndWritesACommentedTemplate(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.yml");
        LagRadarConfig config = ConfigLoader.load(file);

        assertEquals(45.0, config.thresholds().msptEnter(), 0.01);
        assertTrue(Files.exists(file), "the default file should be written for the admin to edit");

        String written = Files.readString(file);
        assertTrue(written.contains("#"), "the shipped config must be commented");
        assertTrue(written.contains("mspt-enter"));
        assertTrue(written.contains("Find what's causing the lag"));
    }

    @Test
    void partialFileKeepsDefaultsForOmittedKeys(@TempDir Path dir) throws Exception {
        LagRadarConfig config = write(dir, "thresholds:\n  mspt-enter: 60.0\n", new ArrayList<>());
        assertEquals(60.0, config.thresholds().msptEnter(), 0.01);
        assertEquals(35.0, config.thresholds().msptExit(), 0.01, "omitted keys keep their defaults");
        assertEquals(20L, config.diagnostics().censusIntervalSeconds());
    }

    @Test
    void aTypoInAValueWarnsAndFallsBackRatherThanCrashing(@TempDir Path dir) throws Exception {
        List<String> warnings = new ArrayList<>();
        LagRadarConfig config = write(dir,
                "thresholds:\n  mspt-enter: \"not a number\"\n", warnings);

        assertEquals(45.0, config.thresholds().msptEnter(), 0.01);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("mspt-enter")),
                "the admin must be told which key was wrong: " + warnings);
    }

    @Test
    void anInvertedHysteresisBandIsCorrectedNotObeyed(@TempDir Path dir) throws Exception {
        // An exit above enter would arm and disarm on the same value forever,
        // producing an endless stream of alerts.
        List<String> warnings = new ArrayList<>();
        LagRadarConfig config = write(dir,
                "thresholds:\n  mspt-enter: 40.0\n  mspt-exit: 80.0\n", warnings);

        assertTrue(config.thresholds().msptExit() < config.thresholds().msptEnter());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("flicker")), warnings.toString());
    }

    @Test
    void invertedTpsBandIsAlsoCorrected(@TempDir Path dir) throws Exception {
        LagRadarConfig config = write(dir,
                "thresholds:\n  tps-enter: 19.0\n  tps-exit: 15.0\n", new ArrayList<>());
        assertTrue(config.thresholds().tpsExit() > config.thresholds().tpsEnter());
    }

    @Test
    void anAbsurdCensusBudgetIsRefused(@TempDir Path dir) throws Exception {
        // Someone setting this to 500ms would turn Lag Radar into the lag.
        List<String> warnings = new ArrayList<>();
        LagRadarConfig config = write(dir,
                "diagnostics:\n  census-budget-ms: 500.0\n", warnings);

        assertEquals(1.5, config.diagnostics().censusBudgetMillis(), 0.01);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("census-budget-ms")));
    }

    @Test
    void unknownKeysAreToleratedNotFatal(@TempDir Path dir) throws Exception {
        LagRadarConfig config = assertDoesNotThrow(() -> write(dir,
                "thresholds:\n  mspt-enter: 50.0\nnonsense-section:\n  x: 1\n", new ArrayList<>()));
        assertEquals(50.0, config.thresholds().msptEnter(), 0.01);
    }

    @Test
    void unknownTopLevelKeysAreReportable(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.yml");
        Files.writeString(file, "thresholds:\n  mspt-enter: 50.0\nmystery:\n  x: 1\n");
        assertEquals(List.of("mystery"), ConfigLoader.unknownTopLevelKeys(file));
    }

    @Test
    void corruptYamlYieldsDefaults(@TempDir Path dir) throws Exception {
        List<String> warnings = new ArrayList<>();
        LagRadarConfig config = assertDoesNotThrow(() -> write(dir,
                "thresholds:\n\tmspt-enter: [unclosed\n", warnings));
        assertEquals(45.0, config.thresholds().msptEnter(), 0.01);
        assertFalse(warnings.isEmpty(), "the admin should be told the file was ignored");
    }

    @Test
    void anEmptyFileYieldsDefaults(@TempDir Path dir) throws Exception {
        assertEquals(45.0, write(dir, "", new ArrayList<>()).thresholds().msptEnter(), 0.01);
    }

    @Test
    void aSectionWrittenAsAScalarWarnsAndUsesDefaults(@TempDir Path dir) throws Exception {
        List<String> warnings = new ArrayList<>();
        LagRadarConfig config = write(dir, "thresholds: 45\n", warnings);
        assertEquals(45.0, config.thresholds().msptEnter(), 0.01);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("thresholds")));
    }

    @Test
    void booleansAcceptYesAndNo(@TempDir Path dir) throws Exception {
        assertFalse(write(dir, "alerts:\n  enabled: no\n", new ArrayList<>()).alerts().enabled());
        assertTrue(write(dir, "logging:\n  debug: yes\n", new ArrayList<>()).logging().debug());
    }

    // ------------------------------------------------------------------ defaults

    @Test
    void theWebhookIsDisabledByDefault() {
        // The only outbound connection Lag Radar can make must require an
        // explicit, deliberate act by the administrator.
        assertFalse(LagRadarConfig.defaults().alerts().webhookEnabled());
        assertTrue(LagRadarConfig.defaults().alerts().webhookUrl().isEmpty());
    }

    @Test
    void reportRedactionIsOnByDefault() {
        assertTrue(LagRadarConfig.defaults().reports().redact(),
                "reports are meant to be pasted publicly, so redaction must be the default");
    }

    @Test
    void debugLoggingIsOffByDefault() {
        assertFalse(LagRadarConfig.defaults().logging().debug(),
                "excessive logging is itself a performance problem");
    }

    @Test
    void shippedFileMatchesTheCodeDefaults(@TempDir Path dir) throws Exception {
        // A drift between the documented defaults and the real ones would mislead
        // every admin who reads the file to understand the behaviour.
        Path file = dir.resolve("config.yml");
        ConfigLoader.writeDefault(file, message -> { });
        LagRadarConfig fromFile = ConfigLoader.load(file);
        LagRadarConfig fromCode = LagRadarConfig.defaults();

        assertEquals(fromCode.thresholds(), fromFile.thresholds());
        assertEquals(fromCode.alerts(), fromFile.alerts());
        assertEquals(fromCode.diagnostics(), fromFile.diagnostics());
        assertEquals(fromCode.history(), fromFile.history());
        assertEquals(fromCode.reports(), fromFile.reports());
        assertEquals(fromCode.logging(), fromFile.logging());
        assertEquals(fromCode.hotspots().limit(), fromFile.hotspots().limit());
        assertEquals(fromCode.hotspots().growthWeight(), fromFile.hotspots().growthWeight(), 0.001);
    }

    @Test
    void everyEntityWeightIsDocumentedInTheShippedFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.yml");
        ConfigLoader.writeDefault(file, message -> { });
        String content = Files.readString(file);

        for (EntityCategory category : EntityCategory.values()) {
            assertTrue(content.contains(category.configKey() + ":"),
                    "entity weight " + category.configKey() + " is not in the shipped config");
        }
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            assertTrue(content.contains(category.configKey() + ":"),
                    "block entity weight " + category.configKey() + " is not in the shipped config");
        }
    }

    @Test
    void customEntityWeightsAreApplied(@TempDir Path dir) throws Exception {
        LagRadarConfig config = write(dir,
                "hotspots:\n  entity-weights:\n    villager: 9.0\n", new ArrayList<>());
        assertEquals(9.0, config.hotspots().entityWeights().get(EntityCategory.VILLAGER), 0.001);
        assertEquals(1.0, config.hotspots().entityWeights().get(EntityCategory.ITEM), 0.001,
                "omitted weights keep their defaults");
    }

    @Test
    void negativeWeightsAreClampedToZero(@TempDir Path dir) throws Exception {
        LagRadarConfig config = write(dir,
                "hotspots:\n  entity-weights:\n    item: -5.0\n", new ArrayList<>());
        assertEquals(0.0, config.hotspots().entityWeights().get(EntityCategory.ITEM), 0.001);
    }
}
