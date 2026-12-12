package com.jayjeyaruban.brew.ui.runtime

import com.jayjeyaruban.brew.runtime.calculatorDefinition
import kotlin.test.Test

class CatalogTest {
    @Test
    fun acceptsTheBootstrapDefinitionIncludingNestedWidgets() {
        A2uiProjection.validate(calculatorDefinition())
    }
}
