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
package com.lagradar.paper;

import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Renders Lag Radar's platform-neutral text as Adventure components.
 *
 * <p>Pure structural translation, with no formatting decisions of its own. Every
 * colour threshold, layout choice, and piece of wording lives in core, which is what
 * keeps Paper and Fabric output identical.
 */
final class PaperTextRenderer {

    private PaperTextRenderer() {
        throw new AssertionError("No instances.");
    }

    static Component render(LrText text) {
        Component component = Component.text(text.content());

        LrColor color = text.colorOrNull();
        if (color != null) {
            component = component.color(toAdventure(color));
        }
        if (text.style().bold()) {
            component = component.decorate(TextDecoration.BOLD);
        }
        if (text.style().italic()) {
            component = component.decorate(TextDecoration.ITALIC);
        }
        if (text.style().underlined()) {
            component = component.decorate(TextDecoration.UNDERLINED);
        }

        String hover = text.hoverTextOrNull();
        if (hover != null) {
            component = component.hoverEvent(HoverEvent.showText(Component.text(hover)));
        }
        String click = text.clickCommandOrNull();
        if (click != null) {
            component = component.clickEvent(ClickEvent.runCommand(click));
        }

        for (LrText child : text.children()) {
            component = component.append(render(child));
        }
        return component;
    }

    private static NamedTextColor toAdventure(LrColor color) {
        return switch (color) {
            case WHITE -> NamedTextColor.WHITE;
            case GRAY -> NamedTextColor.GRAY;
            case DARK_GRAY -> NamedTextColor.DARK_GRAY;
            case GREEN -> NamedTextColor.GREEN;
            case YELLOW -> NamedTextColor.YELLOW;
            case GOLD -> NamedTextColor.GOLD;
            case RED -> NamedTextColor.RED;
            case DARK_RED -> NamedTextColor.DARK_RED;
            case AQUA -> NamedTextColor.AQUA;
            case BLUE -> NamedTextColor.BLUE;
        };
    }
}
