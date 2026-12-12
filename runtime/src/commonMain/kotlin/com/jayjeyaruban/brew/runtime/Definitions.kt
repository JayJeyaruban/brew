package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class AppDefinition(
    val revision: Long = 1,
    val screen: List<JsonObject>,
    val widgets: Map<String, WidgetDefinition>,
    val instances: List<WidgetInstance>,
    val collections: Map<String, CollectionDefinition> = emptyMap(),
)

@Serializable
data class CollectionDefinition(val fields: Map<String, FieldType>)

@Serializable
data class ActionCapabilities(val reads: Set<String> = emptySet(), val inserts: Set<String> = emptySet())

@Serializable
data class WidgetDefinition(
    val components: List<JsonObject>,
    val fields: Map<String, FieldType>,
    val initializer: String,
    val actions: Map<String, String>,
    val derived: Map<String, DerivedDefinition>,
    val capabilities: Map<String, ActionCapabilities> = emptyMap(),
)

@Serializable
enum class FieldType { STRING, NUMBER, BOOLEAN }

@Serializable
data class DerivedDefinition(val inputs: Map<String, String>, val source: String)

@Serializable
data class WidgetInstance(val id: String, val widget: String, val params: JsonObject)

@Serializable
data class RuntimeSnapshot(
    val definition: AppDefinition,
    val drafts: Map<String, JsonObject>,
    val collections: Map<String, List<JsonObject>> = emptyMap(),
    val nextRecordId: Long = 1,
)

data class InstanceView(val params: JsonObject, val state: JsonObject, val derived: Map<String, JsonObject>)

data class RuntimeView(
    val definition: AppDefinition,
    val instances: Map<String, InstanceView>,
    val collections: Map<String, List<JsonObject>> = emptyMap(),
)

/** No persistence or publication occurs until activation. */
class PendingChange internal constructor(val baseRevision: Long, val definition: AppDefinition)

interface SnapshotStore {
    fun load(): RuntimeSnapshot?

    fun save(snapshot: RuntimeSnapshot)
}
