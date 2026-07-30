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
package com.lagradar.detect;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One detector's verdict at a point in time.
 *
 * @param startedAtMillis when the underlying condition began, not when it was
 *                        confirmed; this is what an incident's onset is taken from
 * @param headline        a plain sentence an admin can read without context
 * @param facts           supporting numbers, insertion-ordered for stable rendering
 */
public record Finding(
        FindingType type,
        Severity severity,
        long startedAtMillis,
        String headline,
        Map<String, String> facts) {

    public Finding {
        facts = Map.copyOf(facts);
    }

    /** Same finding at a different severity, used to cap claims at measured impact. */
    public Finding withSeverity(Severity newSeverity) {
        return new Finding(type, newSeverity, startedAtMillis, headline, facts);
    }

    public static Builder of(FindingType type, Severity severity, long startedAtMillis) {
        return new Builder(type, severity, startedAtMillis);
    }

    /** Builder, so detectors read as a description of the condition rather than plumbing. */
    public static final class Builder {

        private final FindingType type;
        private final Severity severity;
        private final long startedAtMillis;
        private final Map<String, String> facts = new LinkedHashMap<>();
        private String headline = "";

        private Builder(FindingType type, Severity severity, long startedAtMillis) {
            this.type = type;
            this.severity = severity;
            this.startedAtMillis = startedAtMillis;
        }

        public Builder headline(String value) {
            this.headline = value;
            return this;
        }

        public Builder fact(String key, String value) {
            facts.put(key, value);
            return this;
        }

        public Builder fact(String key, double value, String unit) {
            facts.put(key, String.format(java.util.Locale.ROOT, "%.1f%s", value, unit));
            return this;
        }

        public Finding build() {
            return new Finding(type, severity, startedAtMillis, headline, facts);
        }
    }
}
