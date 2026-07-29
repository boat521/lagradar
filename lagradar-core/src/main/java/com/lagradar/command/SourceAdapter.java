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
package com.lagradar.command;

import com.lagradar.platform.Pos;
import com.lagradar.text.LrText;
import java.util.List;
import java.util.Optional;

/**
 * The little each platform must supply for the shared command tree to work.
 *
 * <p>Paper's {@code CommandSourceStack} and Fabric's {@code ServerCommandSource} are
 * different types over the same Brigadier dispatcher, so the tree is generic over the
 * source and this interface bridges the four things it actually needs. That is what
 * lets the entire command surface — parsing, permissions, output, tab completion —
 * be written once.
 *
 * @param <S> the platform's Brigadier command source
 */
public interface SourceAdapter<S> {

    boolean hasPermission(S source, String node);

    void send(S source, LrText text);

    String displayName(S source);

    /** Empty for console, which is why {@code inspect here} must fail gracefully. */
    Optional<Pos> position(S source);

    /** Online player names, used to redact reports. */
    List<String> onlinePlayerNames();
}
