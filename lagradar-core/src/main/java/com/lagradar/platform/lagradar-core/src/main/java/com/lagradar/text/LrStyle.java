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

/** Text decoration flags. */
public record LrStyle(boolean bold, boolean italic, boolean underlined) {

    private static final LrStyle NONE = new LrStyle(false, false, false);

    public static LrStyle none() {
        return NONE;
    }

    public boolean isPlain() {
        return !bold && !italic && !underlined;
    }

    public LrStyle withBold() {
        return new LrStyle(true, italic, underlined);
    }

    public LrStyle withItalic() {
        return new LrStyle(bold, true, underlined);
    }

    public LrStyle withUnderlined() {
        return new LrStyle(bold, italic, true);
    }
}
