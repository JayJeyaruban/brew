package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.time.TimeSource

/** Executes source, never persisted bytecode, in a fresh capability-free engine. */
class ScriptExecutor {
    fun check(source: String) {
        require(source.length <= MAX_SOURCE) { "Script exceeds source limit" }
        evaluate("if (typeof ($source) !== 'function') throw Error('Expected function'); 'ok';")
    }

    fun execute(source: String, input: JsonObject): JsonObject {
        require(source.length <= MAX_SOURCE) { "Script exceeds source limit" }
        val arguments = input.toString()
        require(arguments.length <= MAX_VALUE) { "Script input exceeds limit" }
        val result =
            evaluate(
                """
            (function() {
                'use strict';
                const result = ($source)($arguments);
                if (!result || typeof result !== 'object' || Array.isArray(result) ||
                    typeof result.then === 'function') throw Error('Expected JSON object');
                const encoded = JSON.stringify(result, function(key, value) {
                    if (typeof value === 'number' && !Number.isFinite(value)) throw Error('Non-finite number');
                    if (['undefined','function','symbol','bigint'].includes(typeof value)) throw Error('Non-JSON value');
                    return value;
                });
                if (encoded.length > $MAX_VALUE) throw Error('Script output exceeds limit');
                return encoded;
            })()
                """.trimIndent(),
            )
        return Json.parseToJsonElement(result) as? JsonObject ?: error("Expected JSON object")
    }

    private fun evaluate(program: String): String {
        val engine = QuickJsPlatform.engine()
        try {
            engine.memoryLimit(8L * 1024 * 1024)
            engine.maxStackSize(256L * 1024)
            val started = TimeSource.Monotonic.markNow()
            engine.interruptHandler { started.elapsedNow().inWholeMilliseconds >= 200 }
            engine.evaluate(
                """
                Object.defineProperty(globalThis, 'Date', {value: undefined, writable: false, configurable: false});
                Object.defineProperty(Math, 'random', {value: function() { throw Error('Randomness unavailable'); }, writable: false, configurable: false});
                """.trimIndent(),
            )
            return engine.evaluate(program)
        } finally {
            engine.close()
        }
    }

    companion object {
        private const val MAX_SOURCE = 32_768
        private const val MAX_VALUE = 262_144
    }
}
