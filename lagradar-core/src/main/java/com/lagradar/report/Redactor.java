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
package com.lagradar.report;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Strips personal detail from reports without gutting their usefulness.
 *
 * <p>These reports exist to be pasted into public Discord servers and GitHub
 * issues, which means a report is a small data-disclosure event every time one is
 * shared. Redaction is therefore on by default, and the burden is on the admin to
 * turn it off rather than to remember to turn it on.
 *
 * <p>The line is drawn at "who and where", not "what". Player names, IP addresses
 * and home directory paths go; server version, JVM flags, world names, entity counts
 * and timings all stay, because without them the report cannot do its job.
 */
public final class Redactor {

    private static final Pattern IPV4 =
            Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");

    /** Matches only well-formed IPv6, to avoid eating things like {@code 1::2} in prose. */
    private static final Pattern IPV6 =
            Pattern.compile("\\b(?:[0-9a-fA-F]{1,4}:){2,7}[0-9a-fA-F]{1,4}\\b");

    private static final Pattern UNIX_HOME =
            Pattern.compile("/(?:home|Users)/[^/\\s\"']+");

    private static final Pattern WINDOWS_HOME =
            Pattern.compile("(?i)[A-Z]:\\\\Users\\\\[^\\\\\\s\"']+");

    private static final String REDACTED = "<redacted>";

    private final boolean enabled;
    private final List<String> playerNames;

    public Redactor(boolean enabled) {
        this(enabled, List.of());
    }

    /**
     * @param playerNames names to remove; supplied by the caller because core has no
     *                    way to know them
     */
    public Redactor(boolean enabled, List<String> playerNames) {
        this.enabled = enabled;
        this.playerNames = List.copyOf(playerNames);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String scrub(String text) {
        if (!enabled || text == null || text.isEmpty()) {
            return text;
        }

        String result = text;
        result = IPV4.matcher(result).replaceAll(REDACTED);
        result = IPV6.matcher(result).replaceAll(REDACTED);
        result = UNIX_HOME.matcher(result).replaceAll("/<redacted>");
        result = WINDOWS_HOME.matcher(result).replaceAll("<redacted>");

        for (String name : playerNames) {
            if (name != null && name.length() >= 3) {
                result = result.replace(name, "<player>");
            }
        }
        return result;
    }

    /** A note for the report itself, so readers know what they are not seeing. */
    public String notice() {
        return enabled
                ? "Player names, IP addresses and file paths have been removed from this report."
                : "Redaction is disabled: this report may contain player names and file paths.";
    }
}
