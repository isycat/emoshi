package com.isycat.emoshi.picker

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp

/** The icon [path] draws: one of Material's on its grid of 960 from -960, or one of Fluent's on its grid of 20. */
internal fun iconOf(path: String, material: Boolean): ImageVector {
    val grid = if (material) 960f else 20f
    val icon = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = grid, viewportHeight = grid)
    icon.group(translationY = if (material) grid else 0f) {
        addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
    }
    return icon.build()
}

@Composable
internal fun Icon(path: String, style: PickerStyle, color: Color, modifier: Modifier) {
    val material = !style.windows
    val icon = remember(path) { iconOf(path, material) }
    Image(rememberVectorPainter(icon), null, modifier, colorFilter = ColorFilter.tint(color))
}
