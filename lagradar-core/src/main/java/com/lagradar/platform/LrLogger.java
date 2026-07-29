
package com.lagradar.platform;

/**
 * Logging seam.
 *
 * <p>Debug output is gated by configuration rather than by log level, because
 * excessive logging is itself a performance problem on a busy server and this tool
 * exists to reduce those, not add one.
 */
public interface LrLogger {

    void info(String message);

    void warn(String message);

    void error(String message, Throwable throwable);

    /** Only emitted when the admin has enabled debug logging in config. */
    void debug(String message);
}
