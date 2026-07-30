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
package com.lagradar.fabric;

import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Renders Lag Radar's platform-neutral text as Minecraft components.
 *
 * <p>Pure structural translation with no formatting decisions of its own. Every colour
 * threshold, layout choice and piece of wording lives in core, which is exactly what makes
 * Paper and Fabric output identical rather than merely similar.
 */
final class FabricTextRenderer {

    private FabricTextRenderer() {
        throw new AssertionError("No instances.");
    }

    static Component render(LrText text) {
        MutableComponent component = Component.literal(text.content());

        Style style = Style.EMPTY;
        LrColor color = text.colorOrNull();
        if (color != null) {
            style = style.withColor(toFormatting(color));
        }
        if (text.style().bold()) {
            style = style.withBold(true);
        }
        if (text.style().italic()) {
            style = style.withItalic(true);
        }
        if (text.style().underlined()) {
            style = style.withUnderlined(true);
        }

        String hover = text.hoverTextOrNull();
        if (hover != null) {
            style = style.withHoverEvent(new HoverEvent.ShowText(Component.literal(hover)));
        }
        String click = text.clickCommandOrNull();
        if (click != null) {
            // Minecraft expects the command without its leading slash here.
            style = style.withClickEvent(new ClickEvent.RunCommand(
                    click.startsWith("/") ? click.substring(1) : click));
        }

        component = component.withStyle(style);
        for (LrText child : text.children()) {
            component = component.append(render(child));
        }
        return component;
    }

    private static ChatFormatting toFormatting(LrColor color) {
        return switch (color) {
            case WHITE -> ChatFormatting.WHITE;
            case GRAY -> ChatFormatting.GRAY;
            case DARK_GRAY -> ChatFormatting.DARK_GRAY;
            case GREEN -> ChatFormatting.GREEN;
            case YELLOW -> ChatFormatting.YELLOW;
            case GOLD -> ChatFormatting.GOLD;
            case RED -> ChatFormatting.RED;
            case DARK_RED -> ChatFormatting.DARK_RED;
            case AQUA -> ChatFormatting.AQUA;
            case BLUE -> ChatFormatting.BLUE;
        };
    }
}
