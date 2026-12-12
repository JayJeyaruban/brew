package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** Charge rendered occurrences, not unique definitions, across surface boundaries. */
internal fun enforceRenderBudget(
    definition: AppDefinition,
    screenEdges: Map<String, List<String>>,
    widgetEdges: Map<String, Map<String, List<String>>>,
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
        if (component["component"] == JsonPrimitive("Widget")) {
            visit(component.getValue("instanceId").jsonPrimitive.content, "root", depth + 1)
        }
    }
    visit(null, "root", 0)
}
