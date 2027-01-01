package com.example.ime

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The arrows on the shift key, which Android's icon set does not have. */
object KeyIcons {
    /** Small letters. */
    val Shift = arrow("Shift", isFilled = false)

    /** One capital. */
    val ShiftOnce = arrow("ShiftOnce", isFilled = true)

    /** Capitals until the next tap. */
    val ShiftLocked = arrow("ShiftLocked", isFilled = true, line = "M8 20H16")

    private fun arrow(name: String, isFilled: Boolean, line: String = "") =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                addPathNodes("M12 4L20 12H16V16.5H8V12H4Z$line"),
                fill = if (isFilled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}
