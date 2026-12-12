package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

internal class DefinitionValidator(private val scripts: ScriptExecutor) {
    fun validate(definition: AppDefinition) {
        require(definition.revision > 0)
        require(definition.instances.size in 1..32 && definition.widgets.size in 1..32)
        CollectionTransactions.validateSchemas(definition)
        val instances = definition.instances.associateBy { it.id }
        require(instances.size == definition.instances.size) { "Duplicate widget instance ID" }
        definition.instances.forEach {
            identifier(it.id)
            require(it.widget in definition.widgets) { "Missing widget ${it.widget}" }
        }
        val screenEdges = components(definition.screen, emptySet(), instances.keys)
        val widgetEdges = mutableMapOf<String, Map<String, List<String>>>()
        definition.widgets.forEach { (id, widget) ->
            identifier(id)
            require(widget.fields.size in 1..64 && widget.derived.size <= 64 && widget.actions.size <= 64)
            widget.fields.keys.forEach(::identifier)
            widget.actions.keys.forEach(::identifier)
            widget.derived.keys.forEach(::identifier)
            require(widget.initializer in widget.actions) { "Missing initializer action" }
            require(widget.capabilities.keys.all { it in widget.actions } && widget.initializer !in widget.capabilities) {
                "Initializers cannot have collection capabilities"
            }
            widget.capabilities.values.forEach { capability ->
                require((capability.reads + capability.inserts).all { it in definition.collections }) { "Unknown collection capability" }
            }
            widgetEdges[id] = components(widget.components, widget.actions.keys, instances.keys)
            widget.actions.values.forEach(scripts::check)
            widget.derived.values.forEach { derived ->
                scripts.check(derived.source)
                derived.inputs.forEach { (name, path) ->
                    identifier(name)
                    val parts = path.split('/').drop(1)
                    require(path.startsWith('/') && parts.size >= 2) { "Invalid dependency $path" }
                    require(
                        when (parts[0]) {
                            "state" -> parts[1] in widget.fields
                            "derived" -> parts[1] in widget.derived
                            "params" -> true
                            "collections" -> parts[1] in definition.collections
                            else -> false
                        },
                    ) { "Missing dependency $path" }
                }
            }
            order(widget)
        }
        topological(instances.keys) { id ->
            definition.widgets
                .getValue(instances.getValue(id).widget)
                .components
                .filter { it["component"] == JsonPrimitive("Widget") }
                .map { it.getValue("instanceId").jsonPrimitive.content }
        }
        enforceRenderBudget(definition, screenEdges, widgetEdges)
    }

    fun validateRuntime(view: RuntimeView) {
        validateTextListValues(view)
        val definition = view.definition
        val instances = definition.instances.map { it.id }.toSet()
        val screenEdges = components(definition.screen, emptySet(), instances)
        val widgetEdges =
            definition.widgets.mapValues { (_, widget) ->
                components(widget.components, widget.actions.keys, instances)
            }
        enforceRenderBudget(definition, screenEdges, widgetEdges, view)
    }

    fun order(widget: WidgetDefinition): List<String> = topological(widget.derived.keys) { id ->
        widget.derived
            .getValue(id)
            .inputs.values
            .filter { it.startsWith("/derived/") }
            .map { it.split('/')[2] }
    }

    fun validateDraft(widget: WidgetDefinition, draft: JsonObject) {
        require(draft.keys == widget.fields.keys) { "Draft fields do not match schema" }
        widget.fields.forEach { (field, type) ->
            val value = draft[field] as? JsonPrimitive
            require(
                value != null &&
                    when (type) {
                        FieldType.STRING -> value.isString
                        FieldType.NUMBER -> !value.isString && value.doubleOrNull?.isFinite() == true
                        FieldType.BOOLEAN -> !value.isString && value.booleanOrNull != null
                    },
            ) { "Invalid value for $field" }
        }
    }

    private fun identifier(value: String) {
        require(value.length in 1..64 && value.matches(Regex("[A-Za-z][A-Za-z0-9_]*"))) { "Invalid identifier $value" }
    }
}

internal fun <T> topological(nodes: Set<T>, dependencies: (T) -> List<T>): List<T> {
    val active = mutableSetOf<T>()
    val visited = mutableSetOf<T>()
    val ordered = mutableListOf<T>()

    fun visit(node: T) {
        require(node in nodes) { "Missing dependency $node" }
        if (node in visited) return
        require(active.add(node)) { "Dependency cycle at $node" }
        dependencies(node).forEach(::visit)
        active.remove(node)
        visited.add(node)
        ordered.add(node)
    }
    nodes.forEach(::visit)
    return ordered
}

private fun components(values: List<JsonObject>, actions: Set<String>, instances: Set<String>): Map<String, List<String>> {
    require(values.size in 1..512) { "Component limit exceeded" }
    val byId = values.associateBy { it["id"]?.jsonPrimitive?.content }
    require(null !in byId && byId.size == values.size && "root" in byId) { "Invalid component IDs or missing root" }
    val edges = mutableMapOf<String, MutableList<String>>()
    values.forEach { component ->
        val id = component.getValue("id").jsonPrimitive.content
        val children = mutableListOf<String>()
        edges[id] = children

        fun inspect(value: JsonElement, depth: Int = 0) {
            require(depth < 48) { "Component nesting limit exceeded" }
            when (value) {
                is JsonArray -> {
                    value.forEach { inspect(it, depth + 1) }
                }

                is JsonObject -> {
                    value.forEach { (key, item) ->
                        if (key in setOf("child", "trigger", "content", "componentId") && item is JsonPrimitive && item.isString) {
                            children += item.content
                        }
                        if (key == "children" && item is JsonArray) children += item.map { it.jsonPrimitive.content }
                        require(key != "children" || item !is JsonObject) {
                            "Dynamic list templates are outside this slice's bounded static composition"
                        }
                        if (key == "event") {
                            val name = (item as? JsonObject)?.get("name")?.jsonPrimitive?.content
                            require(name in actions) { "Missing action $name" }
                        }
                        inspect(item, depth + 1)
                    }
                }

                else -> {
                    Unit
                }
            }
        }
        inspect(component)
        if (component["component"] == JsonPrimitive("Widget")) {
            require(component["instanceId"]?.jsonPrimitive?.content in instances) { "Missing widget instance" }
        }
    }
    topological(byId.keys.filterNotNull().toSet()) { edges.getValue(it) }
    return edges
}
