package com.isycat.emoshi.app

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter

/** emoshi's mark: a colon and a bracket that make a smile. */
internal object Mark : Painter() {
    override val intrinsicSize = Size(SIDE, SIDE)

    override fun DrawScope.onDraw() = scale(size.width / SIDE, size.height / SIDE, Offset.Zero) {
        drawRoundRect(Color(0xFF22212B), size = Size(SIDE, SIDE), cornerRadius = CornerRadius(7f))
        for (y in listOf(11.5f, 20.5f)) drawCircle(Color(0xFFD3CAF5), 2.8f, Offset(10f, y))
        val mouth = Path().apply {
            moveTo(18f, 7.5f)
            relativeCubicTo(5.3f, 4.8f, 5.3f, 12.2f, 0f, 17f)
        }
        drawPath(mouth, Color(0xFFA47EFB), style = Stroke(4f, cap = StrokeCap.Round))
    }

    private const val SIDE = 32f
}
