package com.example.ime

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** What Android's icon set does not have. */
object KeyIcons {
    /** Small letters. */
    val Shift = arrow("Shift", isFilled = false)

    /** One capital. */
    val ShiftOnce = arrow("ShiftOnce", isFilled = true)

    /** Capitals until the next tap. */
    val ShiftLocked = arrow("ShiftLocked", isFilled = true, line = "M8 20H16")

    /** An eye in a frame. */
    val XRay = filled("XRay", "M3 3H8V5H5V8H3ZM16 3H21V8H19V5H16ZM3 16H5V19H8V21H3ZM19 16H21V21H16V19H19ZM12 7.5C8.4 7.5 5.6 9.6 4.4 12C5.6 14.4 8.4 16.5 12 16.5S18.4 14.4 19.6 12C18.4 9.6 15.6 7.5 12 7.5ZM12 14.9A2.9 2.9 0 1 1 12 9.1A2.9 2.9 0 1 1 12 14.9Z")

    /** Two plus signs: many at once. */
    val Batch = filled("Batch", "M5.6 7H7.8V10.9H11.7V13.1H7.8V17H5.6V13.1H1.7V10.9H5.6ZM16.2 7H18.4V10.9H22.3V13.1H18.4V17H16.2V13.1H12.3V10.9H16.2Z")

    /** A hat and a pair of glasses. */
    val Incognito = filled("Incognito", "M8.2 4L7 10H17L15.8 4L12 5.3ZM2.5 11.2H21.5V12.8H2.5ZM7 14A3.3 3.3 0 1 0 10.2 18.1C11.3 17.5 12.7 17.5 13.8 18.1A3.3 3.3 0 1 0 13.9 16.4C12.7 15.9 11.3 15.9 10.1 16.4A3.3 3.3 0 0 0 7 14ZM7 15.6A1.7 1.7 0 1 1 7 19A1.7 1.7 0 1 1 7 15.6ZM17 15.6A1.7 1.7 0 1 1 17 19A1.7 1.7 0 1 1 17 15.6Z")

    private fun filled(name: String, path: String) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(path), PathFillType.EvenOdd, fill = SolidColor(Color.Black)).build()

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
