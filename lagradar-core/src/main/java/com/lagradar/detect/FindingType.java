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

/** The kinds of performance problem Lag Radar recognises. */
public enum FindingType {

    SUSTAINED_HIGH_MSPT("Sustained high tick time"),
    TPS_DEGRADATION("TPS degradation"),
    TICK_SPIKE("Tick spike"),
    SPIKE_STORM("Repeated tick spikes"),
    SUDDEN_CHANGE("Sudden performance change"),
    MEMORY_PRESSURE("Memory pressure"),
    RECURRING("Recurring problem");

    private final String displayName;

    FindingType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
