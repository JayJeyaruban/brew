package com.jayjeyaruban.brew.runtime

/**
 * Host-side contract for a QuickJS engine.
 *
 * Real QuickJS native (via Zipline) is available on JVM / Android / iOS host targets.
 * The browser target explicitly reports unavailable; no unrestricted browser eval substitute.
 */
expect object QuickJsPlatform {
    fun engine(): QuickJsEngine
}

/**
 * Minimal QuickJS engine contract exercised by the stage-1 smoke tests.
 */
interface QuickJsEngine {
    fun evaluate(source: String): String

    fun memoryLimit(bytes: Long)

    fun maxStackSize(bytes: Long)

    fun interruptHandler(handler: () -> Boolean)

    fun memoryUsage(): MemoryUsage

    fun close()
}

/** Snapshot of QuickJS memory usage reported by the engine. */
data class MemoryUsage(val total: Long, val used: Long)
