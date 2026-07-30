
package com.lagradar.platform;

import com.lagradar.census.CategoryCounts;

/**
 * Receives one chunk's counts during a census walk.
 *
 * <p>The return value is how the per-tick time budget is enforced: the sink measures
 * elapsed time and declines to continue once the budget is spent, and the platform
 * stops walking immediately. This is what makes it structurally impossible for the
 * census to cause a tick spike, regardless of world size.
 */
public interface ChunkCensusSink {

    /**
     * @param counts valid only for the duration of this call; the sink must copy
     *               anything it intends to retain
     * @return true to continue walking, false to stop and resume next tick
     */
    boolean accept(ChunkKey key, CategoryCounts counts);
}
