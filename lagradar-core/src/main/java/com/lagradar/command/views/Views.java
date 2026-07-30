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

import com.lagradar.LagRadar;
import com.lagradar.hotspot.Reason;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Glyphs;
import com.lagradar.text.Palette;

/** Shared furniture, so every screen looks like part of the same product. */
final class Views {

    private Views() {
        throw new AssertionError("No instances.");
    }

    /** Plain product banner, used where a section name would only add noise. */
    static LrText banner() {
        return LrText.concat(
                LrText.of(Glyphs.rule().repeat(2) + " ", LrColor.DARK_GRAY),
                LrText.of(LagRadar.NAME, LrColor.AQUA).bold(),
                LrText.of(" " + Glyphs.rule().repeat(24), LrColor.DARK_GRAY));
    }

    /** Consistent header, so an admin always knows which screen they are on. */
    static LrText title(String section) {
        return LrText.concat(
                LrText.of(Glyphs.rule().repeat(2) + " ", LrColor.DARK_GRAY),
                LrText.of(LagRadar.NAME, LrColor.AQUA).bold(),
                LrText.of(" " + Glyphs.middot() + " " + section + " ", LrColor.GRAY),
                LrText.of(Glyphs.rule().repeat(Math.max(2, 28 - section.length())), LrColor.DARK_GRAY));
    }

    /**
     * A reason with its evidence grade attached.
     *
     * <p>The grade is never optional and never separated from the claim. An admin
     * must be able to tell a measurement from an inference without hunting for a
     * legend elsewhere on the screen.
     */
    static LrText reason(Reason reason) {
        return LrText.concat(
                LrText.of("    " + Glyphs.arrow(), LrColor.DARK_GRAY),
                LrText.of(reason.text(), Palette.forEvidence(reason.grade())),
                LrText.of("  [" + reason.grade().label() + "]", LrColor.DARK_GRAY)
                        .hover(reason.grade().explanation()));
    }

    /** Message shown when a screen has nothing to report, phrased as an answer. */
    static LrText nothingToShow(String message) {
        return LrText.of("  " + message, LrColor.GRAY);
    }

    static LrText hint(String message) {
        return LrText.of("  " + message, LrColor.DARK_GRAY);
    }

    static LrText error(String message) {
        return LrText.concat(
                LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                LrText.of(message, LrColor.RED));
    }

    static LrText info(String message) {
        return LrText.concat(
                LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                LrText.of(message, LrColor.WHITE));
    }
}
