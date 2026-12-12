package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class AppDefinition(
    val revision: Long = 1,
    val screen: List<JsonObject>,
    val widgets: Map<String, WidgetDefinition>,
    val instances: List<WidgetInstance>,
)

@Serializable
data class WidgetDefinition(
    val components: List<JsonObject>,
    val fields: Map<String, FieldType>,
    val initializer: String,
    val actions: Map<String, String>,
    val derived: Map<String, DerivedDefinition>,
)

@Serializable
enum class FieldType { STRING, NUMBER, BOOLEAN }

@Serializable
data class DerivedDefinition(val inputs: Map<String, String>, val source: String)

@Serializable
data class WidgetInstance(val id: String, val widget: String, val params: JsonObject)

@Serializable
data class RuntimeSnapshot(val definition: AppDefinition, val drafts: Map<String, JsonObject>)

data class InstanceView(val params: JsonObject, val state: JsonObject, val derived: Map<String, JsonObject>)

data class RuntimeView(val definition: AppDefinition, val instances: Map<String, InstanceView>)

/** No persistence or publication occurs until activation. */
class PendingChange internal constructor(val baseRevision: Long, val definition: AppDefinition)

interface SnapshotStore {
    fun load(): RuntimeSnapshot?

    fun save(snapshot: RuntimeSnapshot)
}
