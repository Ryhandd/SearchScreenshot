package com.ryhandd.searchscreenshot.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** One small set of line icons, all drawn with the same pen. */
object Icons {
    val Search = icon("search", "M11 4.5a6.5 6.5 0 1 0 0 13a6.5 6.5 0 0 0 0 -13z", "M16 16l4.5 4.5")
    val Close = icon("close", "M6 6l12 12", "M18 6L6 18")
    val Back = icon("back", "M15 5l-7 7l7 7")
    val Down = icon("down", "M6.5 9.5l5.5 5.5l5.5 -5.5")
    val Up = icon("up", "M6.5 14.500l5.5 -5.5l5.5 5.5")
    val Check = icon("check", "M5 12.500l4.500 4.500l9.500 -10")
    val Copy = icon(
        "copy",
        "M11 8.500h6a2.500 2.500 0 0 1 2.500 2.500v6a2.500 2.500 0 0 1 -2.500 2.500h-6a2.500 2.500 0 0 1 -2.500 -2.500v-6a2.500 2.500 0 0 1 2.500 -2.500z",
        "M15.500 5.500v-0.200a1.800 1.800 0 0 0 -1.800 -1.800h-7.700a2.500 2.500 0 0 0 -2.500 2.500v7.700a1.800 1.800 0 0 0 1.800 1.800h0.200",
    )
    val Link = icon(
        "link",
        "M10 14a4 4 0 0 0 5.700 0l3 -3a4 4 0 0 0 -5.700 -5.700l-1 1",
        "M14 10a4 4 0 0 0 -5.700 0l-3 3a4 4 0 0 0 5.700 5.700l1 -1",
    )
    val Share = icon(
        "share",
        "M6 9.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 0 0 0 -5z",
        "M17.500 3a2.500 2.500 0 1 0 0 5a2.500 2.500 0 0 0 0 -5z",
        "M17.500 16a2.500 2.500 0 1 0 0 5a2.500 2.500 0 0 0 0 -5z",
        "M8.300 10.800l7 -4",
        "M8.300 13.200l7 4",
    )
    val Delete = icon(
        "delete",
        "M4.500 7h15",
        "M9.500 7v-2.500h5v2.500",
        "M6.500 7l0.800 12.500h9.400l0.800 -12.500",
        "M10.300 11v5",
        "M13.700 11v5",
    )
    val Settings = icon(
        "settings",
        "M4 7h9", "M17 7h3", "M4 17h3", "M11 17h9",
        "M15 5a2 2 0 1 0 0 4a2 2 0 0 0 0 -4z",
        "M9 15a2 2 0 1 0 0 4a2 2 0 0 0 0 -4z",
    )
    val Lock = icon(
        "lock",
        "M7.500 10.500h9a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-9a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z",
        "M8.500 10.500v-3.000a3.500 3.500 0 0 1 7 0v3.000",
        "M12 14.500v2",
    )

    val Star = icon("star", STAR)

    /** Lies under [Star] when it is switched on. */
    val StarFilled: ImageVector = ImageVector.Builder("star_filled", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(STAR), fill = SolidColor(Color.Black)).build()

    /** A line of text that has been blacked out, between two that have not. */
    val Cover = icon("cover", "M4.500 5.500h15", "M4.500 18.500h9", "M4.500 10h15v4h-15z", "M5.500 11.400h13", "M5.500 12.600h13")
    val Clock = icon("clock", "M12 4a8 8 0 1 0 0 16a8 8 0 0 0 0 -16z", "M12 7.800v4.500l3 1.800")

    private const val STAR = "M12 4l2.500 5.100l5.600 0.800l-4.050 3.950l0.950 5.550l-5 -2.620l-5 2.620l0.950 -5.550l-4.050 -3.950l5.600 -0.800z"

    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (path in paths) {
                addPath(
                    pathData = addPathNodes(path),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.9f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
