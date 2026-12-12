package com.jayjeyaruban.brew.runtime

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApplicationRuntimeTest {
    @Test
    fun rejectsExponentialComponentExpansion() = runTest {
        val definition = calculatorDefinition()
        val runtime = ApplicationRuntime.open(MemoryStore(), definition)
        val components =
            (0..12).map { level ->
                val id = if (level == 0) "root" else "n$level"
                val json =
                    if (level == 12) {
                        """{"id":"$id","component":"Text","text":"leaf"}"""
                    } else {
                        """{"id":"$id","component":"Column","children":["n${level + 1}","n${level + 1}"]}"""
                    }
                Json.parseToJsonElement(json) as JsonObject
            }
        val widget = definition.widgets.getValue("calculator").copy(components = components)
        assertFailsWith<IllegalArgumentException> { runtime.stage(definition.copy(widgets = mapOf("calculator" to widget))) }
    }

    @Test
    fun editsAreIsolatedAndResetUsesInstanceParameters() = runTest {
        val runtime = ApplicationRuntime.open(MemoryStore(), calculatorDefinition())
        runtime.write("first", "dose", JsonPrimitive("20"))
        assertEquals(
            JsonPrimitive("1:1.80"),
            runtime.state.value.instances
                .getValue("first")
                .derived
                .getValue("ratio")["label"],
        )
        assertEquals(
            JsonPrimitive("20"),
            runtime.state.value.instances
                .getValue("second")
                .state["dose"],
        )
        runtime.dispatch("first", "reset")
        assertEquals(
            JsonPrimitive("18"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
    }

    @Test
    fun emptyAndZeroInputAreSafe() = runTest {
        val runtime = ApplicationRuntime.open(MemoryStore(), calculatorDefinition())
        for (dose in listOf("", "0", "bad")) {
            runtime.write("first", "dose", JsonPrimitive(dose))
            assertEquals(
                JsonPrimitive("Enter a positive dose and yield"),
                runtime.state.value.instances
                    .getValue("first")
                    .derived
                    .getValue("ratio")["label"],
            )
        }
    }

    @Test
    fun activationPreservesDraftsAndRejectsInvalidOrStaleChanges() = runTest {
        val store = MemoryStore()
        val runtime = ApplicationRuntime.open(store, calculatorDefinition())
        runtime.write("first", "dose", JsonPrimitive("20"))
        val stale = runtime.stage(calculatorDefinition(precision = 1))
        runtime.activate(runtime.stage(calculatorDefinition(precision = 3)))
        assertEquals(
            JsonPrimitive("20"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
        assertEquals(
            JsonPrimitive("1:1.800"),
            runtime.state.value.instances
                .getValue("first")
                .derived
                .getValue("ratio")["label"],
        )
        val accepted = store.saved
        assertFailsWith<IllegalArgumentException> { runtime.activate(stale) }
        val definition = calculatorDefinition()
        val widget = definition.widgets.getValue("calculator")
        assertFailsWith<IllegalArgumentException> {
            runtime.stage(definition.copy(widgets = mapOf("calculator" to widget.copy(actions = emptyMap()))))
        }
        assertEquals(accepted, store.saved)
    }

    @Test
    fun failedPersistenceDoesNotPublishState() = runTest {
        val store = MemoryStore()
        val runtime = ApplicationRuntime.open(store, calculatorDefinition())
        val before = runtime.state.value
        store.fail = true
        assertFailsWith<IllegalStateException> { runtime.write("first", "dose", JsonPrimitive("99")) }
        assertEquals(before, runtime.state.value)
    }
}

internal class MemoryStore : SnapshotStore {
    var saved: RuntimeSnapshot? = null
    var fail = false

    override fun load() = saved

    override fun save(snapshot: RuntimeSnapshot) {
        check(!fail) { "Injected storage failure" }
        saved = snapshot
    }
}
