package com.jayjeyaruban.brew.runtime

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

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
    val state = mutableState.asStateFlow()

    suspend fun write(instanceId: String, field: String, value: JsonElement) = mutate(instanceId) { widget, view ->
        require(field in widget.fields) { "Field is not writable: $field" }
        JsonObject(view.state + (field to value))
    }

    suspend fun dispatch(instanceId: String, action: String, event: JsonObject = JsonObject(emptyMap())) =
        mutate(instanceId) { widget, view ->
            val source = requireNotNull(widget.actions[action]) { "Unknown action $action" }
            val patch = scripts.execute(source, JsonObject(mapOf("params" to view.params, "state" to view.state, "event" to event)))
            require(patch.keys.all { it in widget.fields }) { "Action attempted an undeclared write" }
            JsonObject(view.state + patch)
        }

    private suspend fun mutate(instanceId: String, mutation: (WidgetDefinition, InstanceView) -> JsonObject) = withContext(dispatcher) {
        mutex.withLock {
            val before = state.value
            val instance = before.definition.instances.firstOrNull { it.id == instanceId }
            requireNotNull(instance) { "Unknown instance $instanceId" }
            val widget = before.definition.widgets.getValue(instance.widget)
            val old = before.instances.getValue(instanceId)
            val next = derived.evaluate(widget, old.params, mutation(widget, old), old)
            publish(before.copy(instances = before.instances + (instanceId to next)))
        }
    }

    suspend fun stage(definition: AppDefinition): PendingChange = withContext(dispatcher) {
        mutex.withLock {
            val current = state.value
            val encoded = Json.encodeToString(definition)
            require(encoded.length <= 1_048_576) { "Definition size limit exceeded" }
            val frozen = Json.decodeFromString<AppDefinition>(encoded).copy(revision = current.definition.revision + 1)
            compatible(current.definition, frozen)
            prepare(frozen, current.instances.mapValues { it.value.state })
            PendingChange(current.definition.revision, frozen)
        }
    }

    suspend fun activate(change: PendingChange) = withContext(dispatcher) {
        mutex.withLock {
            val current = state.value
            require(change.baseRevision == current.definition.revision) { "Stale application revision" }
            compatible(current.definition, change.definition)
            // Revalidate and use current drafts: edits since staging must not be overwritten.
            publish(prepare(change.definition.copy(revision = change.baseRevision + 1), current.instances.mapValues { it.value.state }))
        }
    }

    private fun compatible(old: AppDefinition, next: AppDefinition) {
        require(old.instances.map { it.id }.toSet() == next.instances.map { it.id }.toSet()) { "Instance migration is not supported" }
        old.instances.forEach { instance ->
            val replacement = next.instances.first { it.id == instance.id }
            require(old.widgets.getValue(instance.widget).fields == next.widgets.getValue(replacement.widget).fields) {
                "Schema migration is not supported"
            }
        }
    }

    private fun prepare(definition: AppDefinition, drafts: Map<String, JsonObject>): RuntimeView {
        validator.validate(definition)
        presentationValidator(definition)
        require(drafts.keys.all { id -> definition.instances.any { it.id == id } }) { "Unknown saved instance" }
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
                instance.id to derived.evaluate(widget, instance.params, draft)
            }
        return RuntimeView(definition, instances)
    }

    private fun publish(view: RuntimeView) {
        store.save(RuntimeSnapshot(view.definition, view.instances.mapValues { it.value.state }))
        mutableState.value = view
    }

    companion object {
        suspend fun open(
            store: SnapshotStore,
            seed: AppDefinition,
            dispatcher: CoroutineDispatcher = Dispatchers.Default,
            presentationValidator: (AppDefinition) -> Unit = {},
        ): ApplicationRuntime = withContext(dispatcher) {
            val saved = store.load()
            val definition = saved?.definition ?: seed
            require(saved == null || saved.drafts.keys == definition.instances.map { it.id }.toSet()) {
                "Saved drafts are incomplete; refusing to replace them with defaults"
            }
            val runtime = ApplicationRuntime(store, dispatcher, presentationValidator, RuntimeView(definition, emptyMap()))
            val prepared = runtime.prepare(definition, saved?.drafts.orEmpty())
            if (saved == null) runtime.publish(prepared) else runtime.mutableState.value = prepared
            runtime
        }
    }
}
