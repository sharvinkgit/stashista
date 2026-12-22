package com.stashista.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/*
 * The Theva tree on its yellow tile: trunk, branches and round leaves, on a 48-unit grid. It is also what a saved
 * item drops into.
 * shortcut: a simple drawing made for this module, replace its paths with the final logo artwork once that may
 * be added to the repository.
 */
internal fun thevaTree(): ImageVector {
    val builder = ImageVector.Builder("Logo", 48.dp, 48.dp, 48f, 48f)
    fun fill(colour: Long, path: String) =
        builder.addPath(pathData = addPathNodes(path), fill = SolidColor(Color(colour)))

    fill(0xFFFFBF4D, "M12 0h24a12 12 0 0 1 12 12v24a12 12 0 0 1-12 12H12A12 12 0 0 1 0 36V12A12 12 0 0 1 12 0Z")
    builder.addPath(
        pathData = addPathNodes("M24 40V16M24 31 13 24M24 27l11-7M18 42h12"),
        stroke = SolidColor(Color(0xFF6B3A16)),
        strokeLineWidth = 3.5f,
        strokeLineCap = StrokeCap.Round,
    )
    fill(0xFF2E7D4F, leaf(24, 11))
    fill(0xFFD32F2F, leaf(11, 22))
    fill(0xFF1E66D0, leaf(37, 18))
    fill(0xFF3A2118, leaf(12, 33))
    fill(0xFFD32F2F, leaf(36, 31))
    return builder.build()
}

/** A round leaf of radius 6. */
private fun leaf(x: Int, y: Int) = "M${x - 6} ${y}a6 6 0 1 0 12 0a6 6 0 1 0-12 0Z"
