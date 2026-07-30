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
package com.lagradar.paper;

import com.lagradar.LagRadar;
import com.lagradar.platform.LrScheduler;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Keeps file writes and webhook calls off the tick loop.
 *
 * <p>A single daemon thread, not a pool. The work is infrequent and strictly ordered
 * — write history, then write a report — so a pool would add contention and thread
 * count for nothing. Daemon, so a failure to shut down cleanly can never hold the JVM
 * open after the server stops.
 */
public final class PaperScheduler implements LrScheduler {

    private final Plugin plugin;
    private final ExecutorService executor;

    public PaperScheduler(Plugin plugin) {
        this.plugin = plugin;
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, LagRadar.PLUGIN_NAME + " IO");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public void runAsync(Runnable task) {
        if (executor.isShutdown()) {
            return;
        }
        executor.execute(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                // A background failure must never propagate into the server.
                plugin.getLogger().warning(LagRadar.NAME + " background task failed: " + e);
            }
        });
    }

    @Override
    public void runOnServerThread(Runnable task) {
        if (isServerThread()) {
            task.run();
            return;
        }
        Bukkit.getGlobalRegionScheduler().execute(plugin, task);
    }

    @Override
    public boolean isServerThread() {
        return Bukkit.isPrimaryThread();
    }

    /** Drains pending work so incident history is not lost on shutdown. */
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5L, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
