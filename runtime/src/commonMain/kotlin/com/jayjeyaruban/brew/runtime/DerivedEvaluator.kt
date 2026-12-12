package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal class DerivedEvaluator(private val scripts: ScriptExecutor, private val validator: DefinitionValidator) {
    fun evaluate(
        widget: WidgetDefinition,
        params: JsonObject,
        draft: JsonObject,
        previous: InstanceView? = null,
        collections: Map<String, List<JsonObject>> = emptyMap(),
        previousCollections: Map<String, List<JsonObject>> = collections,
    ): InstanceView {
        validator.validateDraft(widget, draft)
        val results = linkedMapOf<String, JsonObject>()
        for (name in validator.order(widget)) {
            val definition = widget.derived.getValue(name)
            val root = root(params, draft, results, collections)
            val inputs = JsonObject(definition.inputs.mapValues { (_, pointer) -> readPointer(root, pointer) })
            val oldInputs =
                previous?.let { old ->
                    val oldRoot = root(old.params, old.state, old.derived, previousCollections)
                    JsonObject(definition.inputs.mapValues { (_, pointer) -> readPointer(oldRoot, pointer) })
                }
            results[name] =
                if (inputs == oldInputs && previous?.derived?.containsKey(name) == true) {
                    previous.derived.getValue(name)
                } else {
                    scripts.execute(definition.source, inputs)
                }
        }
        return InstanceView(params, draft, results)
    }

    private fun root(
        params: JsonObject,
        draft: JsonObject,
        derived: Map<String, JsonObject>,
        collections: Map<String, List<JsonObject>>,
    ) = JsonObject(
        mapOf(
            "params" to params,
            "state" to draft,
            "derived" to JsonObject(derived),
            "collections" to JsonObject(collections.mapValues { JsonArray(it.value) }),
        ),
    )
}

private fun readPointer(root: JsonElement, pointer: String): JsonElement {
    var value = root
    for (part in pointer.removePrefix("/").split('/')) {
        val key = part.replace("~1", "/").replace("~0", "~")
        value = when (val container = value) {
            is JsonObject -> container[key]
            is JsonArray -> key.toIntOrNull()?.let { container.getOrNull(it) }
            else -> null
        } ?: throw IllegalArgumentException("Missing dependency $pointer")
    }
    return value
}
