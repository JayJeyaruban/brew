package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class ScriptExecutorTest {
    private val scripts = ScriptExecutor()

    private fun obj(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun executesPersistedFunctionWithJsonInput() {
        val result = scripts.execute("function(input) { return {total: input.a + input.b}; }", obj("""{"a":2,"b":3}"""))
        assertEquals(obj("""{"total":5}"""), result)
    }

    @Test
    fun isolatesGlobalsBetweenExecutions() {
        scripts.execute("function() { globalThis.leaked = 10; return {}; }", obj("{}"))
        assertEquals(
            obj("""{"absent":true}"""),
            scripts.execute("function() { return {absent: typeof leaked === 'undefined'}; }", obj("{}")),
        )
    }

    @Test
    fun rejectsMalformedAndNonObjectResults() {
        assertFails { scripts.check("function(") }
        assertFails { scripts.execute("function() { return 3; }", obj("{}")) }
        assertFails { scripts.execute("function() { return {bad: NaN}; }", obj("{}")) }
    }

    @Test
    fun interruptsRunawayFunction() {
        assertFails { scripts.execute("function() { while (true) {} }", obj("{}")) }
    }

    @Test
    fun doesNotExposeAmbientTimeOrRandomness() {
        assertFails { scripts.execute("function() { return {now: Date.now()}; }", obj("{}")) }
        assertFails { scripts.execute("function() { return {random: Math.random()}; }", obj("{}")) }
    }
}
