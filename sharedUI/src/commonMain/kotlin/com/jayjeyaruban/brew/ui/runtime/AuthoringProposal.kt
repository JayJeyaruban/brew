package com.jayjeyaruban.brew.ui.runtime

import com.jayjeyaruban.brew.runtime.AppDefinition
import com.jayjeyaruban.brew.runtime.DerivedDefinition
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Small context: one widget's topology, writable fields, dependency names, and collection schemas only. */
internal fun authoringPrompt(request: String, definition: AppDefinition, widgetId: String): String {
    require(request.length in 3..300)
    val widget = definition.widgets.getValue(widgetId)
    val components =
        JsonArray(
            widget.components.map { component ->
                buildJsonObject {
                    put("id", component.getValue("id").jsonPrimitive.content)
                    put("component", component.getValue("component").jsonPrimitive.content)
                    component["children"]?.let { put("children", it) }
                    component["child"]?.let { put("child", it) }
                }
            },
        )
    val context =
        buildJsonObject {
            put(
                "fields",
                JsonArray(
                    widget.fields.keys
                        .sorted()
                        .map(::JsonPrimitive),
                ),
            )
            put(
                "derived",
                JsonArray(
                    widget.derived
                        .filterKeys { id ->
                            widget.components.any { it.toString().contains("/derived/$id/") }
                        }.map { (id, value) ->
                            buildJsonObject {
                                put("id", id)
                                put("inputs", JsonObject(value.inputs.mapValues { JsonPrimitive(it.value) }))
                                put("source", value.source.take(800))
                            }
                        },
                ),
            )
            put("components", components)
            put(
                "collections",
                kotlinx.serialization.json.Json
                    .encodeToJsonElement(definition.collections),
            )
        }
    val attachable =
        widget.components
            .filter { component ->
                component["component"] in setOf(JsonPrimitive("Column"), JsonPrimitive("Row")) &&
                    (component["children"] as? JsonArray)?.isNotEmpty() == true
            }.mapNotNull { it["id"]?.jsonPrimitive?.content }
    require(attachable.isNotEmpty()) { "The selected widget has no supported Column or Row to attach to" }
    val prompt = """Author a small additive UI proposal for one existing widget. User request: $request
Existing widget id: $widgetId. Context: $context
Allowed attachTo ids (choose exactly one of these): ${attachable.joinToString()}.
Return exactly one JSON object with these top-level keys: {"attachTo":"existing parent id","insertAfter":"existing direct child id or null","component":{"id":"newUniqueId","component":"Text","text":"short text or {\"path\":\"/derived/newId/label\"}"},"derived":null OR {"id":"newId","inputs":{"alias":"/collections/name or /state/field or /params/key"},"source":"function(input){ return {label: '...'}; }"} }.
The component object has exactly id, component, and text. Never include textBinding or any other component property. Literal help text goes directly in text as a string and should explain the concept accurately without a calculated formula. If explaining an existing calculation, follow its supplied JavaScript direction exactly and do not reverse the inputs. A data-driven component binds text to the newly added derived label. Only add the Text component as a child of one of the listed allowed attachTo ids. Add at most one derived calculation; no other component types, widget/field/action/collection/schema/instance changes, imports, host APIs, network, or data operations. Generate honest executable JavaScript based only on input bindings and return an object with label. Collection inputs are arrays of saved records; context gives schemas and relevant existing calculation code, never record values. Keep identifiers alphanumeric starting with a letter. No markdown or explanation."""
    require(prompt.length <= 6_000) { "Authoring context exceeds the 6,000-character budget" }
    return prompt
}

internal data class AuthoredProposal(val definition: AppDefinition, val reviewDetails: String, val generatedSource: String)

/** Strictly merges only the allowlisted component/derived additions; all other definition data is retained. */
internal fun mergeAuthoringProposal(raw: String, definition: AppDefinition, widgetId: String): AuthoredProposal {
    require(raw.length <= 4_500) { "Proposal exceeds the 4,500-character output budget" }
    val proposal =
        kotlinx.serialization.json.Json
            .parseToJsonElement(raw)
            .jsonObject
    require(
        proposal.keys.all { it in setOf("attachTo", "insertAfter", "component", "derived") } && "attachTo" in proposal &&
            "component" in proposal,
    ) {
        "Unexpected proposal fields: ${proposal.keys}"
    }
    val widget = definition.widgets.getValue(widgetId)
    val parentId = proposal.getValue("attachTo").jsonPrimitive.content
    val component = proposal.getValue("component").jsonObject
    require(component.keys == setOf("id", "component", "text")) { "Only a text component can be added" }
    val id = component.getValue("id").jsonPrimitive.content
    require(id.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,63}"))) { "Invalid component identifier" }
    require(widget.components.none { it["id"] == JsonPrimitive(id) }) { "Component id already exists" }
    require(component.getValue("component") == JsonPrimitive("Text")) { "Only a text component can be added" }
    val derivedElement = proposal["derived"] ?: JsonNull
    val derived =
        if (derivedElement.toString() == "null") {
            null
        } else {
            val value = derivedElement.jsonObject
            require(value.keys == setOf("id", "inputs", "source")) { "Unexpected calculation fields" }
            val derivedId = value.getValue("id").jsonPrimitive.content
            require(
                derivedId.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,63}")) && derivedId !in widget.derived,
            ) { "Invalid or existing calculation id" }
            val inputs = value.getValue("inputs").jsonObject.mapValues { it.value.jsonPrimitive.content }
            require(inputs.isNotEmpty() && inputs.size <= 8) { "A calculation must use 1–8 declared inputs" }
            require(
                inputs.values.all { path ->
                    (path.startsWith("/state/") && path.removePrefix("/state/") in widget.fields) ||
                        (path.startsWith("/collections/") && path.removePrefix("/collections/") in definition.collections) ||
                        path.startsWith("/params/")
                },
            ) { "Calculation references an undeclared input" }
            val source = value.getValue("source").jsonPrimitive.content
            require(source.length <= 2_800) { "Generated JavaScript exceeds 2,800 characters" }
            DerivedDefinition(inputs, source).also { require(derivedId.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,63}"))) }
        }
    val text: JsonElement = component.getValue("text")
    when (text) {
        is JsonPrimitive -> {
            require(text.isString && text.content.length in 1..240) { "Text must be 1–240 characters" }
        }

        is JsonObject -> {
            require(derived != null && text.keys == setOf("path")) { "Only the added calculation can be bound" }
            val derivedId = (derivedElement.jsonObject.getValue("id")).jsonPrimitive.content
            require(text.getValue("path") == JsonPrimitive("/derived/$derivedId/label")) { "Text binding is outside the new calculation" }
        }

        else -> {
            error("Invalid text component")
        }
    }
    val parentIndex = widget.components.indexOfFirst { it["id"] == JsonPrimitive(parentId) }
    require(parentIndex >= 0) { "Unknown attachment parent" }
    val parent = widget.components[parentIndex]
    require(parent["component"] in setOf(JsonPrimitive("Column"), JsonPrimitive("Row"))) { "Text must attach to a Column or Row" }
    val children = parent["children"] as? JsonArray ?: error("Attachment parent has no static children")
    val insertAfter = proposal["insertAfter"]?.let { if (it == JsonNull) null else it.jsonPrimitive.content }
    val insertIndex =
        if (insertAfter == null) {
            children.size
        } else {
            val childIndex = children.indexOf(JsonPrimitive(insertAfter))
            require(childIndex >= 0) { "insertAfter must name a direct child of the selected parent" }
            childIndex + 1
        }
    val orderedChildren = children.toMutableList().apply { add(insertIndex, JsonPrimitive(id)) }
    val updatedParent = JsonObject(parent + ("children" to JsonArray(orderedChildren)))
    val updatedComponents =
        widget.components.toMutableList().also {
            it[parentIndex] = updatedParent
            it += JsonObject(component)
        }
    val derivedId =
        if (derived == null) {
            null
        } else {
            derivedElement.jsonObject
                .getValue("id")
                .jsonPrimitive.content
        }
    val nextWidget =
        widget.copy(
            components = updatedComponents,
            derived = if (derived == null) widget.derived else widget.derived + (derivedId!! to derived),
        )
    val textDetail =
        when (text) {
            is JsonPrimitive -> "text: \"${text.content}\""
            is JsonObject -> "binding: ${text.getValue("path").jsonPrimitive.content}"
        }
    val placement = if (insertAfter == null) "appended in #$parentId" else "in #$parentId after #$insertAfter"
    val derivedDetail =
        if (derived == null) {
            "No derived calculation."
        } else {
            val inputs =
                derived.inputs.entries
                    .sortedBy { it.key }
                    .joinToString(", ") { (alias, pointer) -> "$alias → $pointer" }
            "Derived #${requireNotNull(derivedId)} inputs: $inputs"
        }
    val reviewDetails = "Component #$id ($textDetail); placement: $placement. $derivedDetail"
    return AuthoredProposal(
        definition.copy(widgets = definition.widgets + (widgetId to nextWidget)),
        reviewDetails,
        derived?.source.orEmpty(),
    )
}
