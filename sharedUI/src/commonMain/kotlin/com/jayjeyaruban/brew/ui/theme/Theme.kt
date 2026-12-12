package com.jayjeyaruban.brew.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.materialkolor.DynamicMaterialTheme

@Composable
internal fun Theme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    DynamicMaterialTheme(
        seedColor = Color(0xFFFF9249),
        isDark = isDark,
        content = { Surface(content = content) },
    )
}
