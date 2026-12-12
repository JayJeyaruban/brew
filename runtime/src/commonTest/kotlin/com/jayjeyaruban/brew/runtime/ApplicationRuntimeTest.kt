package com.jayjeyaruban.brew.runtime

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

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
        assertFailsWith<IllegalArgumentException> {
            runtime.stage(calculatorDefinition(), expectedBaseRevision = 1)
        }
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

    @Test
    fun savedRecordsAreAtomicIsolatedAndDurable() = runTest {
        val store = MemoryStore()
        val base = calculatorDefinition()
        val oldWidget = base.widgets.getValue("calculator")
        val widget =
            oldWidget.copy(
                actions =
                    oldWidget.actions +
                        (
                            "save" to
                                "function(input) { const dose = Number(input.state.dose), yielded = Number(input.state.yield); if (!Number.isFinite(dose) || !Number.isFinite(yielded) || dose <= 0 || yielded <= 0) throw Error('invalid'); return {patch: input.params.defaults, inserts: { brews: [{dose: dose, yield: yielded}]}}; }"
                        ),
                capabilities = mapOf("save" to ActionCapabilities(inserts = setOf("brews"))),
                derived =
                    oldWidget.derived +
                        mapOf(
                            "count" to
                                DerivedDefinition(
                                    mapOf("records" to "/collections/brews"),
                                    "function(input) { return {value: input.records.length}; }",
                                ),
                        ),
            )
        val definition =
            base.copy(
                widgets = mapOf("calculator" to widget),
                collections = mapOf("brews" to CollectionDefinition(mapOf("dose" to FieldType.NUMBER, "yield" to FieldType.NUMBER))),
            )
        val runtime = ApplicationRuntime.open(store, definition)
        runtime.write("first", "dose", JsonPrimitive("19"))
        runtime.dispatch("first", "save")
        assertEquals(
            JsonPrimitive("18"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
        assertEquals(
            JsonPrimitive("20"),
            runtime.state.value.instances
                .getValue("second")
                .state["dose"],
        )
        assertEquals(
            1,
            runtime.state.value.collections
                .getValue("brews")
                .size,
        )
        assertEquals(
            JsonPrimitive(1),
            runtime.state.value.instances
                .getValue("second")
                .derived
                .getValue("count")["value"],
        )
        val id =
            runtime.state.value.collections
                .getValue("brews")
                .single()
                .getValue("id")
        val restored = ApplicationRuntime.open(store, calculatorDefinition())
        assertEquals(
            id,
            restored.state.value.collections
                .getValue("brews")
                .single()
                .getValue("id"),
        )
    }

    @Test
    fun failedEffectsDoNotAllocateIdsOrPublish() = runTest {
        val base = calculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                actions =
                    base.widgets.getValue("calculator").actions +
                        ("save" to "function(input) { return {patch: {}, inserts: {brews: [{dose: 'bad'}]}}; }"),
                capabilities = mapOf("save" to ActionCapabilities(inserts = setOf("brews"))),
            )
        val store = MemoryStore()
        val runtime =
            ApplicationRuntime.open(
                store,
                base.copy(
                    widgets = mapOf("calculator" to widget),
                    collections =
                        mapOf("brews" to CollectionDefinition(mapOf("dose" to FieldType.NUMBER))),
                ),
            )
        val before = runtime.state.value
        assertFailsWith<IllegalArgumentException> { runtime.dispatch("first", "save") }
        assertEquals(before, runtime.state.value)
        assertEquals(emptyList(), store.saved?.collections?.getValue("brews"))
        val added =
            widget.copy(
                actions =
                    widget.actions + ("save" to "function(input) { return {patch: {}, inserts: {other: [{dose: 2}]}}; }"),
            )
        val badRuntime =
            ApplicationRuntime.open(
                MemoryStore(),
                base.copy(
                    widgets = mapOf("calculator" to added),
                    collections =
                        mapOf("brews" to CollectionDefinition(mapOf("dose" to FieldType.NUMBER))),
                ),
            )
        assertFailsWith<IllegalArgumentException> { badRuntime.dispatch("first", "save") }
    }

    @Test
    fun additiveCollectionActivationPreservesCurrentDraftsAndRejectsSchemaEdits() = runTest {
        val runtime = ApplicationRuntime.open(MemoryStore(), calculatorDefinition())
        runtime.write("first", "dose", JsonPrimitive("27"))
        val current = runtime.state.value.definition
        val proposal =
            runtime.stage(
                current.copy(collections = current.collections + ("notes" to CollectionDefinition(mapOf("text" to FieldType.STRING)))),
            )
        runtime.write("second", "yield", JsonPrimitive("64"))
        runtime.activate(proposal)
        assertEquals(
            JsonPrimitive("27"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
        assertEquals(
            JsonPrimitive("64"),
            runtime.state.value.instances
                .getValue("second")
                .state["yield"],
        )
        assertEquals(
            emptyList(),
            runtime.state.value.collections
                .getValue("notes"),
        )
        val changed =
            runtime.state.value.definition.copy(
                collections =
                    runtime.state.value.definition.collections +
                        ("notes" to CollectionDefinition(mapOf("text" to FieldType.NUMBER))),
            )
        assertFailsWith<IllegalArgumentException> { runtime.stage(changed) }
    }

    @Test
    fun legacySnapshotDefaultsCollectionMetadata() {
        val legacy = """{"definition":${Json.encodeToString(
            legacyCalculatorDefinition(),
        )},"drafts":{"first":{"dose":"18","yield":"36"},"second":{"dose":"20","yield":"50"}}}"""
        val restored = Json.decodeFromString<RuntimeSnapshot>(legacy)
        assertEquals(emptyMap(), restored.collections)
        assertEquals(1L, restored.nextRecordId)
        assertEquals(emptyMap(), restored.definition.collections)
    }

    @Test
    fun storageFailureDoesNotPublishRecordOrConsumeItsId() = runTest {
        val base = legacyCalculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                actions =
                    base.widgets.getValue("calculator").actions +
                        ("save" to "function(input) { return {patch: {}, inserts: {brews: [{dose: 18}]}}; }"),
                capabilities = mapOf("save" to ActionCapabilities(inserts = setOf("brews"))),
            )
        val store = MemoryStore()
        val runtime =
            ApplicationRuntime.open(
                store,
                base.copy(
                    widgets = mapOf("calculator" to widget),
                    collections = mapOf("brews" to CollectionDefinition(mapOf("dose" to FieldType.NUMBER))),
                ),
            )
        val before = runtime.state.value
        store.fail = true
        assertFailsWith<IllegalStateException> { runtime.dispatch("first", "save") }
        assertEquals(before, runtime.state.value)
        store.fail = false
        runtime.dispatch("first", "save")
        assertEquals(
            "record-1",
            (
                runtime.state.value.collections
                    .getValue("brews")
                    .single()
                    .getValue("id") as JsonPrimitive
            ).content,
        )
    }

    @Test
    fun ordinaryWriteRetainsUnaffectedDerivedCache() = runTest {
        val base = calculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                derived =
                    base.widgets
                        .getValue("calculator")
                        .derived +
                        (
                            "title" to
                                DerivedDefinition(
                                    mapOf("title" to "/params/title"),
                                    "function(input) { return {value: input.title}; }",
                                )
                        ),
            )
        val runtime = ApplicationRuntime.open(MemoryStore(), base.copy(widgets = mapOf("calculator" to widget)))
        val prior =
            runtime.state.value.instances
                .getValue("first")
                .derived
                .getValue("title")
        runtime.write("first", "dose", JsonPrimitive("19"))
        assertSame(
            prior,
            runtime.state.value.instances
                .getValue("first")
                .derived
                .getValue("title"),
        )
    }

    @Test
    fun collectionCannotDeclareReservedIdField() = runTest {
        val runtime = ApplicationRuntime.open(MemoryStore(), calculatorDefinition())
        assertFailsWith<IllegalArgumentException> {
            runtime.stage(
                calculatorDefinition().copy(
                    collections = mapOf("records" to CollectionDefinition(mapOf("id" to FieldType.STRING))),
                ),
            )
        }
    }

    @Test
    fun exhaustedRecordIdAllocatorRejectsInsertAtomically() = runTest {
        val base = legacyCalculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                actions =
                    base.widgets.getValue("calculator").actions +
                        ("save" to "function(input) { return {patch: {}, inserts: {records: [{value: 1}]}}; }"),
                capabilities = mapOf("save" to ActionCapabilities(inserts = setOf("records"))),
            )
        val store = MemoryStore()
        store.saved =
            RuntimeSnapshot(
                base.copy(
                    widgets = mapOf("calculator" to widget),
                    collections = mapOf("records" to CollectionDefinition(mapOf("value" to FieldType.NUMBER))),
                ),
                mapOf(
                    "first" to JsonObject(mapOf("dose" to JsonPrimitive("18"), "yield" to JsonPrimitive("36"))),
                    "second" to JsonObject(mapOf("dose" to JsonPrimitive("20"), "yield" to JsonPrimitive("50"))),
                ),
                mapOf("records" to emptyList()),
                Long.MAX_VALUE,
            )
        val runtime = ApplicationRuntime.open(store, legacyCalculatorDefinition())
        val before = runtime.state.value
        assertFailsWith<IllegalArgumentException> { runtime.dispatch("first", "save") }
        assertEquals(before, runtime.state.value)
    }

    @Test
    fun fixtureUpgradeAndSavePreserveLegacyDraftsAndFormatting() = runTest {
        val legacy = legacyCalculatorDefinition(3)
        val ratioSource =
            legacy.widgets
                .getValue("calculator")
                .derived
                .getValue("ratio")
                .source
        val store = MemoryStore()
        val runtime = ApplicationRuntime.open(store, legacy)
        runtime.write("first", "dose", JsonPrimitive("22"))
        runtime.write("second", "yield", JsonPrimitive("61"))
        runtime.activate(runtime.stage(savedRecordsDefinition(runtime.state.value.definition)))
        assertEquals(
            ratioSource,
            runtime.state.value.definition.widgets
                .getValue("calculator")
                .derived
                .getValue("ratio")
                .source,
        )
        assertEquals(
            JsonPrimitive("22"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
        assertEquals(
            JsonPrimitive("61"),
            runtime.state.value.instances
                .getValue("second")
                .state["yield"],
        )
        runtime.dispatch("first", "save")
        assertEquals(
            JsonPrimitive("18"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
        assertEquals(
            JsonPrimitive("61"),
            runtime.state.value.instances
                .getValue("second")
                .state["yield"],
        )
        assertEquals(
            JsonPrimitive(1),
            runtime.state.value.instances
                .getValue("second")
                .derived
                .getValue("recordSummary")["count"],
        )
        assertEquals(
            1,
            (
                runtime.state.value.instances
                    .getValue("first")
                    .derived
                    .getValue("recordSummary")["rows"] as JsonArray
            ).size,
        )
    }

    @Test
    fun unauthorizedReadIsAbsentAndMalformedEffectEnvelopeIsRejected() = runTest {
        val base = legacyCalculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                actions =
                    base.widgets.getValue("calculator").actions +
                        mapOf(
                            "inspect" to
                                "function(input) { return {patch: {dose: input.collections.hidden ? 'leaked' : input.state.dose}, inserts: {}}; }",
                            "malformed" to "function(input) { return {patch: {}, inserts: {}, extra: true}; }",
                        ),
                capabilities = mapOf("inspect" to ActionCapabilities(reads = setOf("visible")), "malformed" to ActionCapabilities()),
            )
        val definition =
            base.copy(
                widgets = mapOf("calculator" to widget),
                collections =
                    mapOf(
                        "visible" to CollectionDefinition(mapOf("value" to FieldType.STRING)),
                        "hidden" to CollectionDefinition(mapOf("value" to FieldType.STRING)),
                    ),
            )
        val runtime = ApplicationRuntime.open(MemoryStore(), definition)
        runtime.dispatch("first", "inspect")
        assertEquals(
            JsonPrimitive("18"),
            runtime.state.value.instances
                .getValue("first")
                .state["dose"],
        )
        assertFailsWith<IllegalArgumentException> { runtime.dispatch("first", "malformed") }
    }

    @Test
    fun initializerCannotDeclareCollectionCapabilities() = runTest {
        val base = legacyCalculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                capabilities = mapOf("reset" to ActionCapabilities(reads = setOf("records"))),
            )
        assertFailsWith<IllegalArgumentException> {
            ApplicationRuntime.open(
                MemoryStore(),
                base.copy(
                    widgets = mapOf("calculator" to widget),
                    collections =
                        mapOf("records" to CollectionDefinition(mapOf("value" to FieldType.STRING))),
                ),
            )
        }
    }

    @Test
    fun insertLimitAndCollectionOverflowRejectWithoutPartialState() = runTest {
        val base = legacyCalculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                actions =
                    base.widgets.getValue("calculator").actions + (
                        "save" to "function(input) { return {patch: {}, inserts: {records: Array(65).fill({value: 1})}}; }"
                    ),
                capabilities = mapOf("save" to ActionCapabilities(inserts = setOf("records"))),
            )
        val definition =
            base.copy(
                widgets = mapOf("calculator" to widget),
                collections = mapOf("records" to CollectionDefinition(mapOf("value" to FieldType.NUMBER))),
            )
        val runtime = ApplicationRuntime.open(MemoryStore(), definition)
        val before = runtime.state.value
        assertFailsWith<IllegalArgumentException> { runtime.dispatch("first", "save") }
        assertEquals(before, runtime.state.value)

        val fullStore = MemoryStore()
        val oneInsertWidget =
            widget.copy(
                actions = widget.actions + ("save" to "function(input) { return {patch: {}, inserts: {records: [{value: 1}]}}; }"),
            )
        val fullDefinition = definition.copy(widgets = mapOf("calculator" to oneInsertWidget))
        fullStore.saved = snapshotWithRecords(fullDefinition, 512)
        val full = ApplicationRuntime.open(fullStore, legacyCalculatorDefinition())
        assertFailsWith<IllegalArgumentException> { full.dispatch("first", "save") }
        assertEquals(
            512,
            full.state.value.collections
                .getValue("records")
                .size,
        )
    }

    @Test
    fun invalidTextListOutputRejectsEffectAndRepeatedWidgetsChargeRows() = runTest {
        val seeded = calculatorDefinition()
        val widget = seeded.widgets.getValue("calculator")
        val summary =
            widget.derived.getValue("recordSummary").copy(
                source =
                    "function(input) { return {count: input.records.length, rows: " +
                        "input.records.length ? Array(21).fill('row') : []}; }",
            )
        val invalid =
            seeded.copy(
                widgets =
                    seeded.widgets + ("calculator" to widget.copy(derived = widget.derived + ("recordSummary" to summary))),
            )
        val store = MemoryStore()
        val runtime = ApplicationRuntime.open(store, invalid)
        val before = runtime.state.value
        assertFailsWith<IllegalArgumentException> { runtime.dispatch("first", "save") }
        assertEquals(before, runtime.state.value)
        assertEquals(emptyList(), store.saved?.collections?.getValue("brews"))

        val list20 = summary.copy(source = "function(input) { return {count: input.records.length, rows: Array(20).fill('row')}; }")
        val repeatedWidget = widget.copy(derived = widget.derived + ("recordSummary" to list20))
        val screen =
            listOf(
                Json.parseToJsonElement(
                    """{"id":"root","component":"Column","children":${Json.encodeToString(List(80) { "first" })}}""",
                ) as JsonObject,
                Json.parseToJsonElement("""{"id":"first","component":"Widget","instanceId":"first"}""") as JsonObject,
            )
        assertFailsWith<IllegalArgumentException> {
            ApplicationRuntime.open(
                MemoryStore(),
                seeded.copy(screen = screen, widgets = seeded.widgets + ("calculator" to repeatedWidget)),
            )
        }
    }

    @Test
    fun stageThenSaveThenActivatePreservesNewRecordsAndRejectsSchemaRemoval() = runTest {
        val runtime = ApplicationRuntime.open(MemoryStore(), calculatorDefinition())
        val proposal =
            runtime.stage(
                runtime.state.value.definition.copy(
                    collections =
                        runtime.state.value.definition.collections + ("notes" to CollectionDefinition(mapOf("text" to FieldType.STRING))),
                ),
            )
        runtime.dispatch("first", "save")
        runtime.activate(proposal)
        assertEquals(
            1,
            runtime.state.value.collections
                .getValue("brews")
                .size,
        )
        assertEquals(
            emptyList(),
            runtime.state.value.collections
                .getValue("notes"),
        )
        assertFailsWith<IllegalArgumentException> {
            runtime.stage(
                runtime.state.value.definition
                    .copy(collections = runtime.state.value.definition.collections - "brews"),
            )
        }
    }

    private fun snapshotWithRecords(definition: AppDefinition, count: Int): RuntimeSnapshot {
        val records =
            (1..count).map { id ->
                JsonObject(mapOf("value" to JsonPrimitive(1), "id" to JsonPrimitive("record-$id")))
            }
        return RuntimeSnapshot(
            definition,
            mapOf(
                "first" to JsonObject(mapOf("dose" to JsonPrimitive("18"), "yield" to JsonPrimitive("36"))),
                "second" to JsonObject(mapOf("dose" to JsonPrimitive("20"), "yield" to JsonPrimitive("50"))),
            ),
            mapOf("records" to records),
            count + 1L,
        )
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
