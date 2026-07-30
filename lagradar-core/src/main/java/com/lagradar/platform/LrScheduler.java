
package com.lagradar.platform;

/**
 * Thread placement for work that must not run on the tick loop.
 *
 * <p>Analysis, incident persistence, report writing, and webhook delivery all go
 * async. A diagnostics tool that blocks the server thread writing a report about the
 * server being slow would be self-defeating.
 */
public interface LrScheduler {

    /** Runs off the server thread. Used for I/O and analysis. */
    void runAsync(Runnable task);

    /** Runs on the server thread at the next opportunity. */
    void runOnServerThread(Runnable task);

    boolean isServerThread();
}
