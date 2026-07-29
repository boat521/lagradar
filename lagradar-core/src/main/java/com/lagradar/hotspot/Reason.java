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
package com.lagradar.hotspot;

/**
 * One piece of evidence about why somewhere is suspicious, carrying its own grade.
 *
 * <p>Reasons are always rendered with their grade attached. An admin should never
 * have to guess whether they are reading a measurement or an inference.
 */
public record Reason(EvidenceGrade grade, String text) {

    public static Reason observed(String text) {
        return new Reason(EvidenceGrade.OBSERVED, text);
    }

    public static Reason correlated(String text) {
        return new Reason(EvidenceGrade.CORRELATED, text);
    }

    public static Reason knownPattern(String text) {
        return new Reason(EvidenceGrade.KNOWN_PATTERN, text);
    }
}
