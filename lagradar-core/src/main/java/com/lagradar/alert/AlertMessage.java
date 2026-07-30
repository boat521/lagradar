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
package com.lagradar.alert;

import com.lagradar.detect.Severity;
import com.lagradar.text.LrText;

/**
 * A composed alert, ready for delivery.
 *
 * <p>Carries both a rich form for in-game chat and a plain form for console, log
 * files, and webhooks, so the same message reaches every destination without being
 * rebuilt.
 *
 * @param plainSummary flattened text; also what the causal-language test inspects
 */
public record AlertMessage(Severity severity, AlertKind kind, LrText body, String plainSummary) {

    /** Why this alert is being sent. Drives the anti-spam rules in {@link AlertGate}. */
    public enum AlertKind {

        /** An incident just opened. */
        OPENED,

        /** An open incident got materially worse. Always worth interrupting for. */
        ESCALATED,

        /** An incident ended. Admins must always learn that it is over. */
        RESOLVED
    }

    public static AlertMessage of(Severity severity, AlertKind kind, LrText body) {
        return new AlertMessage(severity, kind, body, body.plain());
    }
}
