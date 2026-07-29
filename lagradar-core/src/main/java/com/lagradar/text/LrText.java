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
package com.lagradar.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * An immutable styled-text tree.
 *
 * <p>Every piece of Lag Radar's output is built from these, in core, once. Paper
 * renders them to Adventure components and Fabric to vanilla text, but neither
 * platform makes a formatting decision. That is what keeps the two outputs identical
 * and lets every view be snapshot-tested without a server running.
 *
 * <p>Nodes carry optional hover text and a click-to-run command, because the
 * investigation flow (alert to hotspots to inspect) should be clicking rather than
 * transcribing coordinates out of chat.
 */
public final class LrText {

    private static final LrText EMPTY = new LrText("", null, LrStyle.none(), null, null, List.of());
    private static final LrText NEWLINE = new LrText("\n", null, LrStyle.none(), null, null, List.of());

    private final String content;
    private final LrColor color;
    private final LrStyle style;
    private final String hoverText;
    private final String clickCommand;
    private final List<LrText> children;

    private LrText(
            String content,
            LrColor color,
            LrStyle style,
            String hoverText,
            String clickCommand,
            List<LrText> children) {
        this.content = content;
        this.color = color;
        this.style = style;
        this.hoverText = hoverText;
        this.clickCommand = clickCommand;
        this.children = children;
    }

    public static LrText empty() {
        return EMPTY;
    }

    public static LrText newline() {
        return NEWLINE;
    }

    public static LrText of(String content) {
        return new LrText(Objects.requireNonNull(content, "content"),
                null, LrStyle.none(), null, null, List.of());
    }

    public static LrText of(String content, LrColor color) {
        return new LrText(Objects.requireNonNull(content, "content"),
                color, LrStyle.none(), null, null, List.of());
    }

    /** Concatenates without separators. */
    public static LrText concat(LrText... parts) {
        return concat(Arrays.asList(parts));
    }

    public static LrText concat(List<LrText> parts) {
        return new LrText("", null, LrStyle.none(), null, null, List.copyOf(parts));
    }

    /** Joins with a newline between each element. */
    public static LrText lines(List<LrText> parts) {
        List<LrText> joined = new ArrayList<>(parts.size() * 2);
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                joined.add(NEWLINE);
            }
            joined.add(parts.get(i));
        }
        return concat(joined);
    }

    public static LrText lines(LrText... parts) {
        return lines(Arrays.asList(parts));
    }

    public LrText color(LrColor newColor) {
        return new LrText(content, newColor, style, hoverText, clickCommand, children);
    }

    public LrText bold() {
        return new LrText(content, color, style.withBold(), hoverText, clickCommand, children);
    }

    public LrText italic() {
        return new LrText(content, color, style.withItalic(), hoverText, clickCommand, children);
    }

    /** Text shown when the reader hovers this node. */
    public LrText hover(String text) {
        return new LrText(content, color, style, text, clickCommand, children);
    }

    /**
     * Command run when the reader clicks this node.
     *
     * @param command including the leading slash, e.g. {@code /lagradar inspect world 12 -40}
     */
    public LrText runOnClick(String command) {
        return new LrText(content, color, style, hoverText, command, children);
    }

    public LrText append(LrText other) {
        List<LrText> combined = new ArrayList<>(children.size() + 1);
        combined.addAll(children);
        combined.add(other);
        return new LrText(content, color, style, hoverText, clickCommand, List.copyOf(combined));
    }

    public LrText append(String text) {
        return append(of(text));
    }

    public String content() {
        return content;
    }

    /** @return the colour, or null to inherit */
    public LrColor colorOrNull() {
        return color;
    }

    public LrStyle style() {
        return style;
    }

    /** @return hover text, or null */
    public String hoverTextOrNull() {
        return hoverText;
    }

    /** @return click command, or null */
    public String clickCommandOrNull() {
        return clickCommand;
    }

    public List<LrText> children() {
        return Collections.unmodifiableList(children);
    }

    /** Flattened plain string, for console output, logs, webhooks, and test assertions. */
    public String plain() {
        StringBuilder sb = new StringBuilder();
        appendPlain(sb);
        return sb.toString();
    }

    private void appendPlain(StringBuilder sb) {
        sb.append(content);
        for (LrText child : children) {
            child.appendPlain(sb);
        }
    }

    @Override
    public String toString() {
        return "LrText{" + plain() + "}";
    }
}
