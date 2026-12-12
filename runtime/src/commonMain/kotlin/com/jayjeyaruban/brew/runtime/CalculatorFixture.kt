package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** New-install bootstrap. Runtime logic never special-cases this definition or its fields. */
fun calculatorDefinition(precision: Int = 2): AppDefinition = savedRecordsDefinition(legacyCalculatorDefinition(precision))

/** The original definition is retained to model and upgrade persisted pre-record installations. */
fun legacyCalculatorDefinition(precision: Int = 2): AppDefinition {
    require(precision in 1..4)
    return Json.decodeFromString(
        """
        {
          "screen": [
            {"id":"root","component":"Column","children":["first","second"]},
            {"id":"first","component":"Widget","instanceId":"first"},
            {"id":"second","component":"Widget","instanceId":"second"}
          ],
          "widgets": {
            "calculator": {
              "fields":{"dose":"STRING","yield":"STRING"},
              "initializer":"reset",
              "actions":{"reset":"function(input) { return input.params.defaults; }"},
              "derived":{
                "ratio":{
                  "inputs":{"dose":"/state/dose","yielded":"/state/yield"},
                  "source":"function(input) { const dose = Number(input.dose), yielded = Number(input.yielded); if (!Number.isFinite(dose) || !Number.isFinite(yielded) || dose <= 0 || yielded <= 0) return {label: 'Enter a positive dose and yield'}; return {label: '1:' + (yielded / dose).toFixed($precision)}; }"
                }
              },
              "components":[
                {"id":"root","component":"Card","child":"form"},
                {"id":"form","component":"Column","children":["title","dose","yield","ratio","reset"]},
                {"id":"title","component":"Text","text":{"path":"/params/title"}},
                {"id":"dose","component":"TextField","label":"Dose (g)","value":{"path":"/state/dose"},"variant":"number"},
                {"id":"yield","component":"TextField","label":"Yield (g)","value":{"path":"/state/yield"},"variant":"number"},
                {"id":"ratio","component":"Text","text":{"path":"/derived/ratio/label"}},
                {"id":"resetLabel","component":"Text","text":"Reset to defaults"},
                {"id":"reset","component":"Button","child":"resetLabel","action":{"event":{"name":"reset"}}}
              ]
            }
          },
          "instances":[
            {"id":"first","widget":"calculator","params":{"title":"Morning brew","defaults":{"dose":"18","yield":"36"}}},
            {"id":"second","widget":"calculator","params":{"title":"Afternoon brew","defaults":{"dose":"20","yield":"50"}}}
          ]
        }
        """.trimIndent(),
    )
}

/** Additive fixture definition proposal; existing drafts, parameters and ratio source are untouched. */
fun savedRecordsDefinition(definition: AppDefinition): AppDefinition {
    if ("brews" in definition.collections) return definition
    val widget = definition.widgets["calculator"] ?: error("Calculator fixture is unavailable")
    val form = widget.components.first { it["id"] == JsonPrimitive("form") }
    val formChildren = form["children"] as? JsonArray ?: error("Calculator form is unavailable")
    val components = widget.components.toMutableList()
    components[components.indexOf(form)] =
        JsonObject(
            form + (
                "children" to
                    JsonArray(
                        formChildren +
                            listOf(
                                JsonPrimitive("save"),
                                JsonPrimitive("recordCount"),
                                JsonPrimitive("recordHistory"),
                            ),
                    )
            ),
        )
    components +=
        listOf(
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive("saveLabel"),
                    "component" to JsonPrimitive("Text"),
                    "text" to JsonPrimitive("Save and reset this draft"),
                ),
            ),
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive("save"),
                    "component" to JsonPrimitive("Button"),
                    "child" to JsonPrimitive("saveLabel"),
                    "action" to JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive("save"))))),
                ),
            ),
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive("recordCount"),
                    "component" to JsonPrimitive("Text"),
                    "text" to JsonObject(mapOf("path" to JsonPrimitive("/derived/recordSummary/countLabel"))),
                ),
            ),
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive("recordHistory"),
                    "component" to JsonPrimitive("TextList"),
                    "items" to JsonObject(mapOf("path" to JsonPrimitive("/derived/recordSummary/rows"))),
                ),
            ),
        )
    val actions =
        widget.actions + (
            "save" to
                "function(input) { const dose = Number(input.state.dose), yielded = Number(input.state.yield); if (!Number.isFinite(dose) || !Number.isFinite(yielded) || dose <= 0 || yielded <= 0) throw Error('Dose and yield must be positive finite numbers'); return {patch: input.params.defaults, inserts: {brews: [{dose: dose, yield: yielded}]}}; }"
        )
    val summary =
        DerivedDefinition(
            mapOf("records" to "/collections/brews"),
            "function(input) { const records = input.records; return {count: records.length, countLabel: 'Saved records: ' + records.length, rows: records.slice(-20).reverse().map(function(record) { return record.dose + ' g dose · ' + record.yield + ' g yield · 1:' + (record.yield / record.dose).toFixed(2); })}; }",
        )
    val enhanced =
        widget.copy(
            components = components,
            actions = actions,
            capabilities = widget.capabilities + ("save" to ActionCapabilities(inserts = setOf("brews"))),
            derived = widget.derived + ("recordSummary" to summary),
        )
    return definition.copy(
        widgets = definition.widgets + ("calculator" to enhanced),
        collections =
            definition.collections + ("brews" to CollectionDefinition(mapOf("dose" to FieldType.NUMBER, "yield" to FieldType.NUMBER))),
    )
}
