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

import java.util.Optional;

/**
 * A single performance condition, evaluated once per second.
 *
 * <p>Detectors hold only their own gate state. All shared measurement lives in the
 * context, so detectors stay small enough to reason about individually and can be
 * tested without an engine.
 */
public interface Detector {

    FindingType type();

    /** @return a finding when the condition currently holds, otherwise empty */
    Optional<Finding> evaluate(DetectorContext context);

    /** Clears gate state, e.g. on configuration reload. */
    default void reset() {
        // Stateless detectors need do nothing.
    }
}
