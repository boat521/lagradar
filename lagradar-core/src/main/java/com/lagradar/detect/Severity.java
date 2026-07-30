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

/**
 * How bad something is.
 *
 * <p>{@code NOTICE} exists specifically so that interesting-but-harmless events have
 * somewhere to live that does not generate an alert. A single tick spike is real
 * information and worth recording; treating it as a problem is how performance tools
 * train admins to ignore them.
 */
public enum Severity {

    /** Nothing to report. */
    OK("Healthy"),

    /** Worth knowing, never alerted on, never opens an incident. */
    NOTICE("Notice"),

    /** A real problem. Opens an incident and alerts. */
    WARN("Warning"),

    /** Substantially degraded. */
    SEVERE("Severe"),

    /** The server is barely keeping up. */
    CRITICAL("Critical");

    private final String displayName;

    Severity(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean atLeast(Severity other) {
        return ordinal() >= other.ordinal();
    }

    public boolean isWorseThan(Severity other) {
        return ordinal() > other.ordinal();
    }

    /** The threshold at which an incident opens and an alert is worth sending. */
    public boolean warrantsIncident() {
        return atLeast(WARN);
    }

    public static Severity max(Severity a, Severity b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
