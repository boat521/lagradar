package com.lagradar.text;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TextsTest {

    /**
     * Glyph mode is auto-detected from the console encoding, which differs between a
     * developer's terminal and CI. These tests pin it so they assert a known set.
     */
    @BeforeEach
    void useUnicodeGlyphs() {
        Glyphs.useAscii(false);
    }

    @AfterEach
    void restoreDetectedGlyphs() {
        Glyphs.useAscii(!Glyphs.consoleSupportsUnicode());
    }

    @Test
    void asciiFallbackKeepsWidthAndAvoidsUnencodableCharacters() {
        // A legacy Windows console renders block drawing as question marks, which was
        // confirmed on a real Paper server, so there has to be a readable fallback.
        Glyphs.useAscii(true);
        String rendered = Texts.sparkline(new double[] {0, 2, 4, 7}, 5, 7).plain();
        assertEquals(4, rendered.length());
        assertTrue(rendered.chars().allMatch(c -> c < 128), "fallback must be pure ASCII: " + rendered);

        String bar = Texts.bar(0.5, 10, LrColor.GREEN).plain();
        assertEquals(10, bar.length());
        assertTrue(bar.chars().allMatch(c -> c < 128), "fallback must be pure ASCII: " + bar);
    }

    @Test
    void sparklineUsesTheFullGlyphRangeAndKeepsWidth() {
        String rendered = Texts.sparkline(new double[] {0, 1, 2, 3, 4, 5, 6, 7}, 5, 7).plain();
        assertEquals(8, rendered.codePointCount(0, rendered.length()));
        assertTrue(rendered.startsWith("▁"));
        assertTrue(rendered.endsWith("█"));
    }

    @Test
    void flatSeriesDoesNotDivideByZero() {
        String rendered = Texts.sparkline(new double[] {20, 20, 20, 20}, 45, 90).plain();
        assertEquals(4, rendered.codePointCount(0, rendered.length()));
    }

    @Test
    void emptySeriesIsHandled() {
        assertDoesNotThrow(() -> Texts.sparkline(new double[] {}, 45, 90));
        assertDoesNotThrow(() -> Texts.sparkline(null, 45, 90));
        assertEquals("", Texts.sparkline(new double[] {}, 45, 90).plain());
    }

    @Test
    void sparklineColoursByThresholdNotByPosition() {
        // A rising series that stays healthy should be entirely green, even though
        // its last value is the largest observed. Colour means severity, not rank.
        LrText rendered = Texts.sparkline(new double[] {5, 10, 15, 20}, 45, 90);
        assertTrue(collectColors(rendered).stream().allMatch(c -> c == LrColor.GREEN));
    }

    private static List<LrColor> collectColors(LrText text) {
        List<LrColor> colors = new java.util.ArrayList<>();
        if (text.colorOrNull() != null) {
            colors.add(text.colorOrNull());
        }
        text.children().forEach(child -> colors.addAll(collectColors(child)));
        return colors;
    }

    @Test
    void numbersUseGroupingSeparators() {
        assertEquals("3,412", Texts.numberText(3412));
        assertEquals("0", Texts.numberText(0));
        assertEquals("1,234,567", Texts.numberText(1234567));
    }

    @Test
    void durationsAreReadableAtAGlance() {
        assertEquals("45s", Texts.durationText(Duration.ofSeconds(45)));
        assertEquals("2m 10s", Texts.durationText(Duration.ofSeconds(130)));
        assertEquals("5m", Texts.durationText(Duration.ofMinutes(5)));
        assertEquals("1h 5m", Texts.durationText(Duration.ofMinutes(65)));
        assertEquals("2h", Texts.durationText(Duration.ofHours(2)));
        assertEquals("0s", Texts.durationText(Duration.ofSeconds(-5)), "negatives must not print");
    }

    @Test
    void tableColumnsAlignOnTheirLastCharacter() {
        String rendered = Texts.table(
                List.of(new String[] {"world", "1,200"}, new String[] {"world_nether", "34"}),
                new Texts.Alignment[] {Texts.Alignment.LEFT, Texts.Alignment.RIGHT}).plain();

        String[] lines = rendered.split("\n");
        assertEquals(lines[0].length(), lines[1].length(),
                "right-aligned numbers must line up:\n" + rendered);
    }

    @Test
    void emptyTableRendersNothingRatherThanBlankLines() {
        assertEquals("", Texts.table(List.of(), new Texts.Alignment[] {Texts.Alignment.LEFT}).plain());
    }

    @Test
    void barReflectsTheFractionAndIsClamped() {
        assertEquals(10, Texts.bar(1.5, 10, LrColor.RED).plain().codePointCount(0,
                Texts.bar(1.5, 10, LrColor.RED).plain().length()), "over-full must not overflow");
        assertTrue(Texts.bar(0.0, 10, LrColor.GREEN).plain().startsWith("░"));
    }

    @Test
    void plainRenderingStripsStylingForConsoleAndTests() {
        LrText styled = LrText.of("Healthy", LrColor.GREEN).bold().hover("all good").runOnClick("/lagradar");
        assertEquals("Healthy", styled.plain());
    }

    @Test
    void linesJoinsWithNewlines() {
        assertEquals("a\nb\nc",
                LrText.lines(LrText.of("a"), LrText.of("b"), LrText.of("c")).plain());
    }

    @Test
    void clickAndHoverSurviveOnTheNode() {
        LrText node = LrText.of("area").hover("3,412 items").runOnClick("/lagradar inspect world 1 2");
        assertEquals("3,412 items", node.hoverTextOrNull());
        assertEquals("/lagradar inspect world 1 2", node.clickCommandOrNull());
    }

    @Test
    void textIsImmutableUnderModification() {
        LrText original = LrText.of("base");
        LrText modified = original.color(LrColor.RED).append(" more");
        assertEquals("base", original.plain(), "builders must not mutate in place");
        assertEquals("base more", modified.plain());
    }
}
