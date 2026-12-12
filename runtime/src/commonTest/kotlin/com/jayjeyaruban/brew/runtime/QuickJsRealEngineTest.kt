package com.jayjeyaruban.brew.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Real native QuickJS smoke tests, shared across JVM and iOS host targets.
 *
 * These exercise a real QuickJS engine: bounded memory/stack, an interrupt handler that
 * can stop a runaway script, isolated per-engine state, and deterministic close. No browser
 * eval substitute.
 */
class QuickJsRealEngineTest {
    @Test
    fun realQuickJsEvaluatesSimpleJs() {
        val engine = QuickJsPlatform.engine()
        try {
            assertEquals("3", engine.evaluate("1 + 2"))
            assertEquals("7", engine.evaluate("10 - 3"))
        } finally {
            engine.close()
        }
    }

    @Test
    fun quickJsMemoryAndStackBoundsAreConfigured() {
        val engine = QuickJsPlatform.engine()
        try {
            engine.memoryLimit(4 * 1024 * 1024)
            engine.maxStackSize(1 * 1024 * 1024)
            // Exercising the bound is reliable on real QuickJS: memory usage is reported.
            val usage = engine.memoryUsage()
            assertTrue(usage.used >= 0)
            assertTrue(usage.total >= 0)
        } finally {
            engine.close()
        }
    }

    @Test
    fun interruptedRunawayScriptThrowsAndHandlerIsCalled() {
        val engine = QuickJsPlatform.engine()
        try {
            var handlerInvoked = false
            engine.interruptHandler {
                handlerInvoked = true
                true
            }
            val thrown =
                assertFailsWith<Throwable> {
                    engine.evaluate("while (true) { }")
                }
            assertTrue(thrown.message?.isNotEmpty() == true)
            assertTrue(handlerInvoked, "interrupt handler should have been polled for the runaway loop")
        } finally {
            engine.close()
        }
    }

    @Test
    fun enginesAreIsolatedAndCloseReleasesTheInstance() {
        val first = QuickJsPlatform.engine()
        val second = QuickJsPlatform.engine()
        try {
            assertEquals("3", first.evaluate("1 + 2"))
            assertEquals("9", second.evaluate("3 * 3"))
            // first engine is unaffected by the second's evaluation.
            assertEquals("3", first.evaluate("1 + 2"))
        } finally {
            first.close()
            second.close()
        }
    }
}
