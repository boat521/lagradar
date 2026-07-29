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

import com.lagradar.census.CensusResult;
import java.util.List;

/**
 * Everything the ranker weighs.
 *
 * @param degraded whether performance is currently a problem. When it is not, the
 *                 ranker still lists what stands out but never manufactures an
 *                 {@code UNKNOWN} verdict, since there is nothing to explain.
 */
public record RankingInputs(
        List<Hotspot> hotspots,
        CensusResult census,
        boolean degraded,
        double heapFraction,
        double gcFraction,
        double chunkChurnPerSecond,
        int playerDelta,
        int players) {

    public RankingInputs {
        hotspots = List.copyOf(hotspots);
    }

    public static RankingInputs healthy() {
        return new RankingInputs(List.of(), CensusResult.empty(), false, 0.4, 0.01, 0.0, 0, 0);
    }
}
