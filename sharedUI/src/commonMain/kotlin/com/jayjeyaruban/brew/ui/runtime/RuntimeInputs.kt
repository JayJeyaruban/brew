package com.jayjeyaruban.brew.ui.runtime

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.ynagai.a2ui.compose.ComponentRenderer
import dev.ynagai.a2ui.compose.rememberString

/** Only the edit buffer is local; settled values always come from Brew. */
internal fun runtimeTextField(edit: (instance: String, field: String, value: String, settled: () -> Unit) -> Unit): ComponentRenderer =
    ComponentRenderer { scope, modifier ->
        val accepted = scope.rememberString("value").orEmpty()
        val label = scope.rememberString("label").orEmpty()
        val variant = scope.rememberString("variant")
        val binding = scope.binding("value")
        val field = binding?.tokens?.takeIf { it.size == 2 && it.first() == "state" }?.last()
        var text by remember(scope) { mutableStateOf(accepted) }
        var pending by remember(scope) { mutableStateOf<String?>(null) }
        LaunchedEffect(accepted) {
            if (pending == null || accepted == pending) {
                text = accepted
                pending = null
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                if (field != null) {
                    text = value
                    pending = value
                    edit(scope.surfaceId, field, value) {
                        if (pending == value) {
                            text = scope.string("value").orEmpty()
                            pending = null
                        }
                    }
                }
            },
            modifier = modifier.fillMaxWidth().padding(8.dp),
            label = { Text(label) },
            singleLine = variant != "longText",
            readOnly = field == null,
            keyboardOptions = KeyboardOptions(keyboardType = if (variant == "number") KeyboardType.Decimal else KeyboardType.Text),
        )
    }
