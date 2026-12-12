package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** Charge rendered occurrences, not unique definitions, across surface boundaries. */
internal fun enforceRenderBudget(
    definition: AppDefinition,
    screenEdges: Map<String, List<String>>,
    widgetEdges: Map<String, Map<String, List<String>>>,
    runtime: RuntimeView? = null,
) {
    val instances = definition.instances.associateBy { it.id }
    val screenNodes = definition.screen.associateBy { it.getValue("id").jsonPrimitive.content }
    val widgetNodes =
        definition.widgets.mapValues { (_, widget) ->
            widget.components.associateBy { it.getValue("id").jsonPrimitive.content }
        }
    var remaining = 2048

    fun visit(surface: String?, node: String, depth: Int) {
        require(depth <= 64 && --remaining >= 0) { "Expanded widget rendering exceeds depth or node budget" }
        val widget = surface?.let { instances.getValue(it).widget }
        val component = (if (widget == null) screenNodes else widgetNodes.getValue(widget)).getValue(node)
        val edges = if (widget == null) screenEdges else widgetEdges.getValue(widget)
        edges.getValue(node).forEach { visit(surface, it, depth + 1) }
        if (component["component"] == JsonPrimitive("TextList") && runtime != null) {
            val value = textListRows(component, surface?.let(runtime.instances::getValue), runtime.collections)
            require(value.size == 0 || depth < 64) { "Expanded widget rendering exceeds depth or node budget" }
            remaining -= value.size
            require(remaining >= 0) { "Expanded widget rendering exceeds depth or node budget" }
        }
        if (component["component"] == JsonPrimitive("Widget")) {
            visit(component.getValue("instanceId").jsonPrimitive.content, "root", depth + 1)
        }
    }
    visit(null, "root", 0)
}

internal fun validateTextListValues(runtime: RuntimeView) {
    runtime.definition.screen
        .filter { it["component"] == JsonPrimitive("TextList") }
        .forEach { textListRows(it, null, runtime.collections) }
    runtime.definition.instances.forEach { instance ->
        val widget = runtime.definition.widgets.getValue(instance.widget)
        widget.components
            .filter { it["component"] == JsonPrimitive("TextList") }
            .forEach { textListRows(it, runtime.instances.getValue(instance.id), runtime.collections) }
    }
}

private fun textListRows(component: JsonObject, view: InstanceView?, collections: Map<String, List<JsonObject>>): JsonArray {
    val binding = component["items"] as? JsonObject ?: error("TextList items must be data-bound")
    val path = (binding["path"] as? JsonPrimitive)?.content ?: error("TextList items must be data-bound")
    val value = resolveBinding(view, collections, path) as? JsonArray ?: error("TextList items must be a string array")
    require(value.size <= 20 && value.all { (it as? JsonPrimitive)?.isString == true }) {
        "TextList must contain at most 20 strings"
    }
    return value
}

private fun resolveBinding(view: InstanceView?, collections: Map<String, List<JsonObject>>, pointer: String): JsonElement {
    require(pointer.startsWith("/")) { "Invalid TextList binding" }
    val roots = mutableMapOf<String, JsonElement>("collections" to JsonObject(collections.mapValues { JsonArray(it.value) }))
    if (view != null) {
        roots +=
            mapOf(
                "params" to view.params,
                "state" to view.state,
                "derived" to JsonObject(view.derived),
            )
    }
    var current: JsonElement = JsonObject(roots)
    pointer.removePrefix("/").split('/').forEach { encoded ->
        val part = encoded.replace("~1", "/").replace("~0", "~")
        current = when (val parent = current) {
            is JsonObject -> parent[part]
            is JsonArray -> part.toIntOrNull()?.let(parent::getOrNull)
            else -> null
        } ?: error("Missing TextList binding $pointer")
    }
    return current
}
