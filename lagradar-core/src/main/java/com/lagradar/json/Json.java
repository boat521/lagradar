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
package com.lagradar.json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A minimal JSON reader and writer.
 *
 * <p>Lag Radar reads and writes exactly two kinds of file, and both are its own. That
 * does not justify adding Gson or Jackson to two shaded jars that ship to thousands
 * of servers, so this covers the subset actually needed and nothing else.
 *
 * <p>The parser is deliberately forgiving in one respect only: callers are expected
 * to catch {@link JsonException} and carry on with defaults, because a damaged
 * history file must never stop a server from starting.
 */
public final class Json {

    /** Thrown for any malformed input. Callers should degrade rather than propagate. */
    public static final class JsonException extends RuntimeException {

        public JsonException(String message) {
            super(message);
        }
    }

    private Json() {
        throw new AssertionError("No instances.");
    }

    // ------------------------------------------------------------------- writing

    /** Builds a JSON object, preserving insertion order for readable diffs. */
    public static final class Obj {

        private final Map<String, Object> values = new LinkedHashMap<>();

        public Obj put(String key, String value) {
            values.put(key, value);
            return this;
        }

        public Obj put(String key, long value) {
            values.put(key, value);
            return this;
        }

        public Obj put(String key, double value) {
            values.put(key, value);
            return this;
        }

        public Obj put(String key, boolean value) {
            values.put(key, value);
            return this;
        }

        public Obj put(String key, Obj value) {
            values.put(key, value);
            return this;
        }

        public Obj put(String key, Arr value) {
            values.put(key, value);
            return this;
        }

        Map<String, Object> values() {
            return values;
        }
    }

    /** Builds a JSON array. */
    public static final class Arr {

        private final List<Object> values = new ArrayList<>();

        public Arr add(Obj value) {
            values.add(value);
            return this;
        }

        public Arr add(String value) {
            values.add(value);
            return this;
        }

        public Arr add(double value) {
            values.add(value);
            return this;
        }

        List<Object> values() {
            return values;
        }
    }

    public static Obj object() {
        return new Obj();
    }

    public static Arr array() {
        return new Arr();
    }

    public static String write(Obj object) {
        StringBuilder out = new StringBuilder(1024);
        writeValue(out, object, 0);
        return out.toString();
    }

    public static String write(Arr array) {
        StringBuilder out = new StringBuilder(1024);
        writeValue(out, array, 0);
        return out.toString();
    }

    private static void writeValue(StringBuilder out, Object value, int indent) {
        switch (value) {
            case null -> out.append("null");
            case Obj obj -> writeObject(out, obj, indent);
            case Arr arr -> writeArray(out, arr, indent);
            case String s -> writeString(out, s);
            case Boolean b -> out.append(b);
            case Double d -> out.append(formatDouble(d));
            case Float f -> out.append(formatDouble(f.doubleValue()));
            default -> out.append(value);
        }
    }

    private static void writeObject(StringBuilder out, Obj obj, int indent) {
        if (obj.values().isEmpty()) {
            out.append("{}");
            return;
        }
        out.append("{\n");
        int i = 0;
        for (Map.Entry<String, Object> entry : obj.values().entrySet()) {
            indent(out, indent + 1);
            writeString(out, entry.getKey());
            out.append(": ");
            writeValue(out, entry.getValue(), indent + 1);
            if (++i < obj.values().size()) {
                out.append(',');
            }
            out.append('\n');
        }
        indent(out, indent);
        out.append('}');
    }

    private static void writeArray(StringBuilder out, Arr arr, int indent) {
        if (arr.values().isEmpty()) {
            out.append("[]");
            return;
        }
        out.append("[\n");
        for (int i = 0; i < arr.values().size(); i++) {
            indent(out, indent + 1);
            writeValue(out, arr.values().get(i), indent + 1);
            if (i < arr.values().size() - 1) {
                out.append(',');
            }
            out.append('\n');
        }
        indent(out, indent);
        out.append(']');
    }

    private static void indent(StringBuilder out, int level) {
        out.append("  ".repeat(level));
    }

    private static String formatDouble(double value) {
        if (!Double.isFinite(value)) {
            return "0";
        }
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return String.valueOf((long) value);
        }
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static void writeString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    // ------------------------------------------------------------------- reading

    /**
     * Parses JSON into {@code Map}, {@code List}, {@code String}, {@code Double},
     * {@code Boolean}, and {@code null}.
     *
     * @throws JsonException on any malformed input
     */
    public static Object parse(String text) {
        Parser parser = new Parser(text);
        parser.skipWhitespace();
        Object value = parser.readValue();
        parser.skipWhitespace();
        if (!parser.atEnd()) {
            throw new JsonException("trailing content at position " + parser.position());
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object value = parse(text);
        if (!(value instanceof Map)) {
            throw new JsonException("expected an object at the top level");
        }
        return (Map<String, Object>) value;
    }

    private static final class Parser {

        private final String text;
        private int index;

        Parser(String text) {
            this.text = text;
        }

        int position() {
            return index;
        }

        boolean atEnd() {
            return index >= text.length();
        }

        void skipWhitespace() {
            while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
                index++;
            }
        }

        Object readValue() {
            if (atEnd()) {
                throw new JsonException("unexpected end of input");
            }
            char c = text.charAt(index);
            return switch (c) {
                case '{' -> readObject();
                case '[' -> readArray();
                case '"' -> readString();
                case 't', 'f' -> readBoolean();
                case 'n' -> readNull();
                default -> readNumber();
            };
        }

        Map<String, Object> readObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek() == '}') {
                index++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = readString();
                skipWhitespace();
                expect(':');
                skipWhitespace();
                map.put(key, readValue());
                skipWhitespace();
                char c = next();
                if (c == '}') {
                    return map;
                }
                if (c != ',') {
                    throw new JsonException("expected ',' or '}' at position " + index);
                }
            }
        }

        List<Object> readArray() {
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek() == ']') {
                index++;
                return list;
            }
            while (true) {
                skipWhitespace();
                list.add(readValue());
                skipWhitespace();
                char c = next();
                if (c == ']') {
                    return list;
                }
                if (c != ',') {
                    throw new JsonException("expected ',' or ']' at position " + index);
                }
            }
        }

        String readString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (atEnd()) {
                    throw new JsonException("unterminated string");
                }
                char c = text.charAt(index++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                char escape = next();
                switch (escape) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (index + 4 > text.length()) {
                            throw new JsonException("truncated unicode escape");
                        }
                        sb.append((char) Integer.parseInt(text.substring(index, index + 4), 16));
                        index += 4;
                    }
                    default -> throw new JsonException("bad escape \\" + escape);
                }
            }
        }

        Boolean readBoolean() {
            if (text.startsWith("true", index)) {
                index += 4;
                return Boolean.TRUE;
            }
            if (text.startsWith("false", index)) {
                index += 5;
                return Boolean.FALSE;
            }
            throw new JsonException("bad literal at position " + index);
        }

        Object readNull() {
            if (!text.startsWith("null", index)) {
                throw new JsonException("bad literal at position " + index);
            }
            index += 4;
            return null;
        }

        Double readNumber() {
            int start = index;
            while (index < text.length() && "+-0123456789.eE".indexOf(text.charAt(index)) >= 0) {
                index++;
            }
            if (start == index) {
                throw new JsonException("expected a value at position " + index);
            }
            try {
                return Double.valueOf(text.substring(start, index));
            } catch (NumberFormatException e) {
                throw new JsonException("bad number at position " + start);
            }
        }

        char peek() {
            if (atEnd()) {
                throw new JsonException("unexpected end of input");
            }
            return text.charAt(index);
        }

        char next() {
            if (atEnd()) {
                throw new JsonException("unexpected end of input");
            }
            return text.charAt(index++);
        }

        void expect(char expected) {
            char actual = next();
            if (actual != expected) {
                throw new JsonException("expected '" + expected + "' but found '" + actual
                        + "' at position " + (index - 1));
            }
        }
    }
}
