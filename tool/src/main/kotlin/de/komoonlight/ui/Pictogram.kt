package de.komoonlight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp

private const val VIEWPORT = 48f

/** Symbole der großen Knöpfe als Linienzeichnung (48 × 48) – im SDK gibt es dafür nichts Passendes. */
enum class Pictogram(val pathData: String) {
    BIKE(
        "M2.5 31A8 8 0 1 0 18.5 31A8 8 0 1 0 2.5 31Z M29.5 31A8 8 0 1 0 45.5 31A8 8 0 1 0 29.5 31Z " +
            "M10.5 31L18 18H31.5L22.5 31Z M16.3 13L22.5 31 M12.8 13H20 M37.5 31L30.2 11.5H35.5"
    ),
    BOOT(
        "M12 7H25V18L36 24.5C40.5 27 42.5 29.5 42.5 34H8C8 25 12 20 12 7Z " +
            "M8 34V40H14.5V37.5H19V40H25.5V37.5H30V40H42.5V34 M19.5 13H25 M19.5 18.5H25 M27 24.5L30 20.5 M31.5 27L34.5 23.5"
    ),
    ARCHIVE("M6 9H42V18H6Z M9.5 18V40H38.5V18 M19 25H29"),
    ROUTE(
        "M6.7 38A3.8 3.8 0 1 0 14.3 38A3.8 3.8 0 1 0 6.7 38Z " +
            "M34.5 25C29 18.5 26.5 15.5 26.5 12A8 8 0 0 1 42.5 12C42.5 15.5 40 18.5 34.5 25Z " +
            "M32.3 12A2.2 2.2 0 1 0 36.7 12A2.2 2.2 0 1 0 32.3 12Z " +
            "M14.5 38H31A4.5 4.5 0 0 0 31 29H19A4.5 4.5 0 0 1 19 20H22"
    ),
}

@Composable
fun PictogramView(pictogram: Pictogram, sizeUnits: Float, modifier: Modifier = Modifier) {
    val path = remember(pictogram) { PathParser().parsePathString(pictogram.pathData).toPath() }
    val color = LightThemeTokens.colors.content
    Canvas(modifier.size(sizeUnits.gridUnitsAsDp())) {
        scale(size.minDimension / VIEWPORT, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
