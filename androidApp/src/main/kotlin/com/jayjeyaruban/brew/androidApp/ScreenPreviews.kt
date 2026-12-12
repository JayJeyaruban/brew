package com.jayjeyaruban.brew.androidApp

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jayjeyaruban.brew.ui.preview.PreviewData
import com.jayjeyaruban.brew.ui.view.brew.BrewEntryScreen
import com.jayjeyaruban.brew.ui.view.home.HomeScreen

private val PreviewIcon =
    ImageVector
        .Builder(
            name = "preview_icon",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color(0xFF444444)),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(4f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 20f)
                lineTo(4f, 20f)
                close()
            }
        }.build()

@Preview(showBackground = true)
@Composable
private fun BrewEntryScreenPreviewAndroidApp() {
    MaterialTheme {
        BrewEntryScreen(
            selectedRecipe = PreviewData.recipes.first(),
            setSelectedRecipe = {},
            recipeOptions = PreviewData.recipes,
            onCancel = {},
            onSave = {},
            closeIconOverride = PreviewIcon,
            saveIconOverride = PreviewIcon,
            positiveImpressionIconOverride = PreviewIcon,
            neutralImpressionIconOverride = PreviewIcon,
            negativeImpressionIconOverride = PreviewIcon,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreviewAndroidApp() {
    MaterialTheme {
        HomeScreen(
            recentBrews = PreviewData.recentBrews,
            onFabPress = {},
            onItemPress = {},
            coffeeIconOverride = PreviewIcon,
            positiveImpressionIconOverride = PreviewIcon,
            neutralImpressionIconOverride = PreviewIcon,
            negativeImpressionIconOverride = PreviewIcon,
        )
    }
}
