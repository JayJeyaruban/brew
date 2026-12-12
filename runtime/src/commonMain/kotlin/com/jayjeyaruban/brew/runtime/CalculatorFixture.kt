package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.Json

/** Bootstrap fixture only. Runtime logic never special-cases this definition or its fields. */
fun calculatorDefinition(precision: Int = 2): AppDefinition {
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
              "actions":{
                "reset":"function(input) { return input.params.defaults; }"
              },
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
