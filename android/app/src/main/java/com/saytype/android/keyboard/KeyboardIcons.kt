package com.saytype.android.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object KeyboardIcons {
    val Mic = stroked("M12 3.5a3 3 0 0 1 3 3v4.5a3 3 0 0 1-6 0V6.5a3 3 0 0 1 3-3z", "M6 11a6 6 0 0 0 12 0", "M12 17v3.5M9 20.5h6")
    val Check = stroked("M5 12.5l4.5 4.5L19 7.5")
    val Close = stroked("M7 7l10 10M17 7L7 17")
    val Globe = stroked("M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M3.5 12h17", "M12 3.5c-5 5-5 12 0 17c5-5 5-12 0-17z")
    val Backspace = stroked("M9 6h10.5a1.5 1.5 0 0 1 1.5 1.5v9a1.5 1.5 0 0 1-1.5 1.5H9l-6-6z", "M11.5 9.5l5 5M16.5 9.5l-5 5")
    val NewLine = stroked("M19 6v5a3 3 0 0 1-3 3H5", "M9 10l-4 4l4 4")
    val Forward = stroked("M5 12h14", "M13 6l6 6l-6 6")
    val Back = stroked("M19 12H5", "M11 6l-6 6l6 6")
    val Search = stroked("M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z", "M15.5 15.5L20 20")
    val Undo = stroked("M8 5L4 9l4 4", "M4 9h10a5 5 0 0 1 0 10H9")
    val Redo = stroked("M16 5l4 4l-4 4", "M20 9H10a5 5 0 0 0 0 10h5")
    val Edit = stroked("M4 20l1-4.5L15 5.5l3.5 3.5L8.5 19z", "M19.5 14v5M17 16.5h5")
    val WholeText = stroked("M6 3.5h12a1 1 0 0 1 1 1v15a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z", "M8.5 8h7M8.5 12h7M8.5 16h4")
    val Paragraph = stroked("M9 8h11M9 12h11M9 16h6", "M4.5 6v12")
    val Lock = stroked("M6.5 11h11a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z", "M8.5 11V8a3.5 3.5 0 0 1 7 0v3")
    val Server = stroked("M5 4.5h14v6H5zM5 13.5h14v6H5z", "M8 7.5h.01M8 16.5h.01")
    val Plus = stroked("M12 5v14M5 12h14")

    private fun stroked(vararg paths: String): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            paths.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
