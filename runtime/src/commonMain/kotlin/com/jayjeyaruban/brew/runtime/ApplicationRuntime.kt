package com.jayjeyaruban.brew.runtime

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class ApplicationRuntime private constructor(
    private val store: SnapshotStore,
    private val dispatcher: CoroutineDispatcher,
    private val presentationValidator: (AppDefinition) -> Unit,
    initial: RuntimeView,
) {
    private val scripts = ScriptExecutor()
    private val validator = DefinitionValidator(scripts)
    private val derived = DerivedEvaluator(scripts, validator)
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(initial)
    private var nextRecordId = 1L
    val state = mutableState.asStateFlow()

    suspend fun write(instanceId: String, field: String, value: JsonElement) = withContext(dispatcher) {
        mutex.withLock {
            val before = state.value
            val instance =
                requireNotNull(before.definition.instances.firstOrNull { it.id == instanceId }) { "Unknown instance $instanceId" }
            val widget = before.definition.widgets.getValue(instance.widget)
            require(field in widget.fields) { "Field is not writable: $field" }
            val old = before.instances.getValue(instanceId)
            val draft = JsonObject(old.state + (field to value))
            val drafts = before.instances.mapValues { if (it.key == instanceId) draft else it.value.state }
            publish(prepare(before.definition, drafts, before.collections, before), nextRecordId)
        }
    }

    suspend fun dispatch(instanceId: String, action: String, event: JsonObject = JsonObject(emptyMap())) = withContext(dispatcher) {
        mutex.withLock {
            val before = state.value
            val instance =
                requireNotNull(before.definition.instances.firstOrNull { it.id == instanceId }) { "Unknown instance $instanceId" }
            val widget = before.definition.widgets.getValue(instance.widget)
            val old = before.instances.getValue(instanceId)
            val source = requireNotNull(widget.actions[action]) { "Unknown action $action" }
            val capability = widget.capabilities[action]
            val readable = capability?.reads.orEmpty()
            val exposed = before.collections.filterKeys { it in readable }
            val input =
                JsonObject(
                    mapOf(
                        "params" to old.params,
                        "state" to old.state,
                        "event" to event,
                        "collections" to JsonObject(exposed.mapValues { JsonArray(it.value) }),
                    ),
                )
            val result = scripts.execute(source, input)
            val effect =
                CollectionTransactions.apply(
                    before.definition,
                    before.collections,
                    capability,
                    result,
                    nextRecordId,
                    widget.fields.keys,
                )
            val draft = JsonObject(old.state + effect.patch)
            val drafts = before.instances.mapValues { if (it.key == instanceId) draft else it.value.state }
            publish(prepare(before.definition, drafts, effect.collections, before, effect.nextId), effect.nextId)
        }
    }

    suspend fun stage(definition: AppDefinition, expectedBaseRevision: Long? = null): PendingChange = withContext(dispatcher) {
        mutex.withLock {
            val current = state.value
            require(expectedBaseRevision == null || expectedBaseRevision == current.definition.revision) { "Stale application revision" }
            val encoded = Json.encodeToString(definition)
            require(encoded.length <= MAX_DEFINITION) { "Definition size limit exceeded" }
            val frozen = Json.decodeFromString<AppDefinition>(encoded).copy(revision = current.definition.revision + 1)
            compatible(current.definition, frozen)
            prepare(frozen, current.instances.mapValues { it.value.state }, collectionsFor(frozen, current.collections))
            PendingChange(current.definition.revision, frozen)
        }
    }

    suspend fun activate(change: PendingChange) = withContext(dispatcher) {
        mutex.withLock {
            val current = state.value
            require(change.baseRevision == current.definition.revision) { "Stale application revision" }
            compatible(current.definition, change.definition)
            publish(
                prepare(
                    change.definition.copy(revision = change.baseRevision + 1),
                    current.instances.mapValues {
                        it.value.state
                    },
                    collectionsFor(change.definition, current.collections),
                ),
                nextRecordId,
            )
        }
    }

    private fun compatible(old: AppDefinition, next: AppDefinition) {
        require(old.instances.map { it.id }.toSet() == next.instances.map { it.id }.toSet()) { "Instance migration is not supported" }
        require(
            old.collections.all { (name, schema) ->
                next.collections[name] == schema
            },
        ) { "Collection schema migration is not supported" }
        old.instances.forEach { instance ->
            val replacement = next.instances.first { it.id == instance.id }
            require(old.widgets.getValue(instance.widget).fields == next.widgets.getValue(replacement.widget).fields) {
                "Schema migration is not supported"
            }
        }
    }

    private fun prepare(
        definition: AppDefinition,
        drafts: Map<String, JsonObject>,
        collections: Map<String, List<JsonObject>>,
        previous: RuntimeView? = null,
        candidateNextId: Long = nextRecordId,
    ): RuntimeView {
        validator.validate(definition)
        presentationValidator(definition)
        require(drafts.keys.all { id -> definition.instances.any { it.id == id } }) { "Unknown saved instance" }
        CollectionTransactions.validateData(definition, collections, candidateNextId)
        val instances =
            definition.instances.associate { instance ->
                val widget = definition.widgets.getValue(instance.widget)
                val draft =
                    drafts[instance.id] ?: scripts.execute(
                        widget.actions.getValue(widget.initializer),
                        JsonObject(
                            mapOf("params" to instance.params, "state" to JsonObject(emptyMap()), "event" to JsonObject(emptyMap())),
                        ),
                    )
                instance.id to
                    derived.evaluate(
                        widget,
                        instance.params,
                        draft,
                        previous?.instances?.get(instance.id),
                        collections,
                        previous?.collections ?: collections,
                    )
            }
        val view = RuntimeView(definition, instances, collections)
        validator.validateRuntime(view)
        return view
    }

    private fun collectionsFor(definition: AppDefinition, current: Map<String, List<JsonObject>>) =
        definition.collections.keys.associateWith { current[it] ?: emptyList() }

    private fun publish(view: RuntimeView, nextId: Long) {
        val snapshot = RuntimeSnapshot(view.definition, view.instances.mapValues { it.value.state }, view.collections, nextId)
        require(Json.encodeToString(snapshot).length <= MAX_SNAPSHOT) { "Saved application exceeds size limit" }
        store.save(snapshot)
        nextRecordId = nextId
        mutableState.value = view
    }

    companion object {
        private const val MAX_DEFINITION = 1_048_576
        private const val MAX_SNAPSHOT = CollectionTransactions.MAX_SNAPSHOT

        suspend fun open(
            store: SnapshotStore,
            seed: AppDefinition,
            dispatcher: CoroutineDispatcher = Dispatchers.Default,
            presentationValidator: (AppDefinition) -> Unit = {},
        ): ApplicationRuntime = withContext(dispatcher) {
            val saved = store.load()
            require(saved == null || Json.encodeToString(saved).length <= MAX_SNAPSHOT) { "Saved application exceeds size limit" }
            val definition = saved?.definition ?: seed
            require(Json.encodeToString(definition).length <= MAX_DEFINITION) { "Definition size limit exceeded" }
            require(
                saved == null || saved.drafts.keys ==
                    definition.instances
                        .map {
                            it.id
                        }.toSet(),
            ) { "Saved drafts are incomplete; refusing to replace them with defaults" }
            val runtime = ApplicationRuntime(store, dispatcher, presentationValidator, RuntimeView(definition, emptyMap()))
            val collections = saved?.collections ?: definition.collections.keys.associateWith { emptyList() }
            require(collections.keys == definition.collections.keys) { "Saved collections do not match definition" }
            runtime.nextRecordId = saved?.nextRecordId ?: 1L
            val prepared = runtime.prepare(definition, saved?.drafts.orEmpty(), collections)
            if (saved == null) runtime.publish(prepared, runtime.nextRecordId) else runtime.mutableState.value = prepared
            runtime
        }
    }
}
