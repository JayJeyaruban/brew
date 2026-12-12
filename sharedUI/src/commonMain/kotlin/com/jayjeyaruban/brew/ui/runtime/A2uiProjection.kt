package com.jayjeyaruban.brew.ui.runtime

import com.jayjeyaruban.brew.runtime.AppDefinition
import com.jayjeyaruban.brew.runtime.RuntimeView
import dev.ynagai.a2ui.compose.A2uiRenderer
import dev.ynagai.a2ui.compose.A2uiRendererConfig
import dev.ynagai.a2ui.compose.BasicCatalog
import dev.ynagai.a2ui.core.protocol.A2uiJson
import dev.ynagai.a2ui.core.protocol.AgentToRendererMessage
import dev.ynagai.a2ui.core.protocol.Component
import dev.ynagai.a2ui.core.protocol.ComponentDefinition
import dev.ynagai.a2ui.core.protocol.CreateSurfaceMessage
import dev.ynagai.a2ui.core.protocol.DeleteSurfaceMessage
import dev.ynagai.a2ui.core.protocol.UpdateDataModelMessage
import dev.ynagai.a2ui.core.validation.CatalogValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class A2uiProjection {
    val renderer = A2uiRenderer(A2uiRendererConfig.Default.withCatalogs(listOf(catalog)))
    private var published: RuntimeView? = null

    /** Called on the UI thread. This cache is never an application-state authority. */
    fun publish(view: RuntimeView) {
        if (published == view) return
        val messages = mutableListOf<AgentToRendererMessage>()
        if (published?.definition != view.definition) {
            renderer.state.surfaces.keys
                .forEach { messages += DeleteSurfaceMessage(it) }
            messages += CreateSurfaceMessage(SCREEN, catalog.catalogId, components = decode(view.definition.screen))
            view.definition.instances.forEach { instance ->
                messages +=
                    CreateSurfaceMessage(
                        instance.id,
                        catalog.catalogId,
                        components =
                            decode(
                                view.definition.widgets
                                    .getValue(instance.widget)
                                    .components,
                            ),
                    )
            }
        }
        view.instances.forEach { (id, instance) ->
            messages +=
                UpdateDataModelMessage(
                    id,
                    value =
                        JsonObject(
                            mapOf(
                                "params" to instance.params,
                                "state" to instance.state,
                                "derived" to JsonObject(instance.derived),
                                "collections" to JsonObject(view.collections.mapValues { JsonArray(it.value) }),
                            ),
                        ),
                )
        }
        messages +=
            UpdateDataModelMessage(
                SCREEN,
                value = JsonObject(mapOf("collections" to JsonObject(view.collections.mapValues { JsonArray(it.value) }))),
            )
        renderer.applyAll(messages)
        published = view
    }

    companion object {
        const val SCREEN = "__screen"
        private const val CATALOG = "https://brew.local/catalog/v1"
        private val supported = setOf("Text", "Row", "Column", "Card", "Divider", "Button", "TextField", "Widget", "TextList")
        private val widgetSchema =
            Json.parseToJsonElement(
                """{"type":"object","properties":{"id":{"type":"string"},"component":{"const":"Widget"},"instanceId":{"type":"string"}},"required":["id","component","instanceId"],"additionalProperties":false}""",
            ) as JsonObject
        private val textListSchema =
            Json.parseToJsonElement(
                """{"type":"object","properties":{"id":{"type":"string"},"component":{"const":"TextList"},"items":{"type":"object","properties":{"path":{"type":"string"}},"required":["path"],"additionalProperties":false}},"required":["id","component","items"],"additionalProperties":false}""",
            ) as JsonObject
        val catalog =
            BasicCatalog.definition.copy(
                catalogId = CATALOG,
                schemaKeywords = extendedSchemaKeywords(),
                components =
                    BasicCatalog.definition.components.filterKeys { it in supported } +
                        mapOf(
                            "Widget" to ComponentDefinition(widgetSchema),
                            "TextList" to ComponentDefinition(textListSchema),
                        ),
            )
        private val validator = CatalogValidator.of(listOf(catalog))

        private fun extendedSchemaKeywords(): Map<String, kotlinx.serialization.json.JsonElement> {
            val original = BasicCatalog.definition.schemaKeywords
            val definitions = original.getValue("\$defs") as JsonObject
            val anyComponent = definitions.getValue("anyComponent") as JsonObject
            val alternatives = supported.map { JsonObject(mapOf("\$ref" to JsonPrimitive("#/components/$it"))) }
            val extended = JsonObject(anyComponent + ("oneOf" to JsonArray(alternatives)))
            return original + mapOf("\$id" to JsonPrimitive(CATALOG), "\$defs" to JsonObject(definitions + ("anyComponent" to extended)))
        }

        fun validate(definition: AppDefinition) {
            val all = listOf(definition.screen) + definition.widgets.values.map { it.components }
            all.flatten().forEach { raw ->
                val component = A2uiJson.strict.decodeFromJsonElement(Component.serializer(), raw)
                val result = validator.validate(component, catalog.catalogId)
                require(result.violations.isEmpty() && result.unsupportedKeywords.isEmpty() && !result.truncated) {
                    "Invalid ${component.component}: ${result.violations.firstOrNull()}"
                }
            }
        }

        private fun decode(components: List<JsonObject>) = components.map {
            A2uiJson.strict.decodeFromJsonElement(Component.serializer(), it)
        }
    }
}
