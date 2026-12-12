package com.jayjeyaruban.brew.runtime

import app.cash.zipline.EngineApi
import app.cash.zipline.InterruptHandler
import app.cash.zipline.QuickJs
import kotlin.OptIn

/**
 * Shared host-side QuickJS engine implementation.
 *
 * Deduplicated across JVM / Android / iOS: [QuickJs.create()] is itself expect/actual in
 * zipline and resolves to the platform native library at link time, so this class needs no
 * per-platform overrides. Only [QuickJsPlatform.engine] is actual per target.
 */
@OptIn(EngineApi::class)
class DefaultQuickJsEngine(private val js: app.cash.zipline.QuickJs) : QuickJsEngine {
    override fun evaluate(source: String): String = js.evaluate(source)?.toString() ?: ""

    override fun memoryLimit(bytes: Long) {
        js.memoryLimit = bytes
    }

    override fun maxStackSize(bytes: Long) {
        js.maxStackSize = bytes
    }

    override fun interruptHandler(handler: () -> Boolean) {
        js.interruptHandler =
            object : InterruptHandler {
                override fun poll(): Boolean = handler()
            }
    }

    override fun memoryUsage(): MemoryUsage {
        val usage = js.memoryUsage
        return MemoryUsage(usage.memoryAllocatedSize, usage.memoryUsedSize)
    }

    override fun close() = js.close()
}
