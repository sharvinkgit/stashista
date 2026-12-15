package com.stashista.core.designsystem

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Corner shapes of one style (DESIGN.md section 4). Read them with `StashistaTheme.shapes`. */
@Immutable
data class StashistaShapes(
    val button: RoundedCornerShape,
    /** Search and text fields, icon buttons. */
    val field: RoundedCornerShape,
    /** Cards and panels. */
    val card: RoundedCornerShape,
    val tile: RoundedCornerShape,
    val tileImage: RoundedCornerShape,
    /** Square product picture. */
    val productImage: RoundedCornerShape,
    val addButton: RoundedCornerShape,
    /** Menus, sheets, dialogs. */
    val menu: RoundedCornerShape,
) {
    /** What Material components use when a screen does not pass a shape. */
    internal fun material() = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = menu,
        large = addButton,
        extraLarge = RoundedCornerShape(24.dp),
    )
}

internal val RegularShapes = StashistaShapes(
    button = RoundedCornerShape(16.dp),
    field = RoundedCornerShape(24.dp),
    card = RoundedCornerShape(20.dp),
    tile = RoundedCornerShape(17.dp),
    tileImage = RoundedCornerShape(12.dp),
    productImage = RoundedCornerShape(14.dp),
    addButton = RoundedCornerShape(20.dp),
    menu = RoundedCornerShape(16.dp),
)

/** The only spacing steps (DESIGN.md section 4). */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    val screenEdge = 16.dp
    val imageToTitle = 8.dp
    val gridGap = 8.dp
    val productGridGap = 12.dp

    /** Smallest touch target. */
    val touchTarget = 48.dp
    val icon = 24.dp
}

/** Everything is flat except these two (DESIGN.md section 4). */
object Elevation {
    val addButton = 3.dp
    /** Menus, sheets and dialogs. */
    val floating = 6.dp
}

/**
 * Grid columns by window width (DESIGN.md section 11). A compact grid makes tiles 20 dp smaller.
 * Read it with `StashistaTheme.grid`.
 */
@Immutable
class GridSpec internal constructor(private val compact: Boolean) {
    private val step get() = if (compact) (-20).dp else 0.dp

    /** Home, folders and profiles: 3 across on a phone. */
    fun tileMinWidth(windowWidth: Dp): Dp = when {
        windowWidth < 600.dp -> 104.dp
        windowWidth < 840.dp -> 120.dp
        else -> 140.dp
    } + step

    fun tiles(windowWidth: Dp): GridCells = GridCells.Adaptive(tileMinWidth(windowWidth))

    /** Products: always 2 across on a phone, adaptive on larger windows. */
    fun products(windowWidth: Dp): GridCells = when {
        windowWidth < 600.dp -> GridCells.Fixed(2)
        windowWidth < 840.dp -> GridCells.Adaptive(200.dp + step)
        else -> GridCells.Adaptive(220.dp + step)
    }

    override fun equals(other: Any?) = other is GridSpec && other.compact == compact
    override fun hashCode() = compact.hashCode()
}
