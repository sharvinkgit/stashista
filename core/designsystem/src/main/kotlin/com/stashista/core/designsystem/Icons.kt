package com.stashista.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's own icons: 24 dp, 1.75 stroke, round ends. Draw them with Material's `Icon`, which tints them with the
 * current content colour. Arrows that point along the reading direction flip in right-to-left languages.
 */
object StashistaIcons {
    // Tabs and navigation
    val Home by lazy { icon("Home", "M4 11 12 4l8 7v9h-5v-6H9v6H4Z") }
    val Products by lazy { icon("Products", "M5 8h14v12H5ZM9 8V7a3 3 0 0 1 6 0v1") }
    val Websites by lazy { icon("Websites", circle(12f, 12f, 8f) + "M4 12h16M12 4c3 3 3 13 0 16M12 4c-3 3-3 13 0 16") }
    val Folder by lazy { icon("Folder", "M3 6h6l2 2h10v11H3Z") }
    val Settings by lazy {
        icon("Settings", "M4 7h9M17 7h3M4 17h3M11 17h9" + circle(15f, 7f, 2f) + circle(9f, 17f, 2f))
    }
    val Back by lazy { icon("Back", "M20 12H5M11 6l-6 6 6 6", mirror = true) }
    val Forward by lazy { icon("Forward", "M4 12h15M13 6l6 6-6 6", mirror = true) }
    val ChevronRight by lazy { icon("ChevronRight", "m9 6 6 6-6 6", mirror = true) }
    val ChevronDown by lazy { icon("ChevronDown", "m6 9 6 6 6-6") }
    val ChevronUp by lazy { icon("ChevronUp", "m6 15 6-6 6 6") }

    // Actions
    val Add by lazy { icon("Add", "M12 5v14M5 12h14") }
    val Remove by lazy { icon("Remove", "M5 12h14") }
    val Close by lazy { icon("Close", "M6 6l12 12M18 6 6 18") }
    val Check by lazy { icon("Check", "m5 12 5 5 9-10") }
    val Search by lazy { icon("Search", circle(11f, 11f, 6f) + "M16 16l4 4") }
    val List by lazy {
        icon("List", "M9 6h11M9 12h11M9 18h11", dots = "M4.5 6h.01M4.5 12h.01M4.5 18h.01", mirror = true)
    }
    val More by lazy { icon("More", "", dots = "M12 5.5h.01M12 12h.01M12 18.5h.01", dotWidth = 3f) }
    val Sort by lazy { icon("Sort", "M8 5v14M5 8l3-3 3 3M16 19V5M13 16l3 3 3-3") }
    val Filter by lazy { icon("Filter", "M4 7h16M7 12h10M10 17h4") }
    val Tidy by lazy { icon("Tidy", "M4 6h10M4 12h7M4 18h10M18 6v12M15 15l3 3 3-3") }
    val Share by lazy { icon("Share", "M12 15V4M8 7l4-4 4 4M5 12v8h14v-8") }
    val Send by lazy { icon("Send", "M20 4 3 11l7 3 3 7ZM10 14 20 4", mirror = true) }
    val Edit by lazy { icon("Edit", "m5 19 1-4L16 5l3 3L9 18Z") }
    val Delete by lazy { icon("Delete", "M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13M10 11v5.5M14 11v5.5") }
    val Refresh by lazy { icon("Refresh", "M20 12a8 8 0 1 1-2.34-5.66M18 3v4h-4") }
    val Sync by lazy { icon("Sync", "M19 9a8 8 0 0 0-14 0M5 15a8 8 0 0 0 14 0M19 4v5h-5M5 20v-5h5") }
    val History by lazy { icon("History", "M4 12a8 8 0 1 0 2.34-5.66M6 3v4h4M12 8v4l3 2") }
    val Browser by lazy { icon("Browser", "M3 5h18v14H3ZM3 9h18M6 7h.01") }
    val OpenExternal by lazy { icon("OpenExternal", "M10 5H5v14h14v-5M14 4h6v6M20 4l-9 9", mirror = true) }
    val Play by lazy { icon("Play", "M8 5.5v13l10.5-6.5Z", filled = true) }

    // Shopping
    val Cart by lazy { icon("Cart", "M3 5h3l2 10h9l2-7H7" + circle(9f, 19f, 1f) + circle(16f, 19f, 1f)) }
    private const val HEART = "M12 20C5 15 3 11.5 3 8.5A4.5 4.5 0 0 1 12 7a4.5 4.5 0 0 1 9 1.5C21 11.5 19 15 12 20Z"
    val Heart by lazy { icon("Heart", HEART) }
    val HeartFilled by lazy { icon("HeartFilled", HEART, filled = true) }

    // State
    val CheckCircle by lazy { icon("CheckCircle", circle(12f, 12f, 8f) + "M8.5 12l2.5 2.5 5-5") }
    val Info by lazy { icon("Info", circle(12f, 12f, 8f) + "M12 11v5", dots = "M12 8h.01") }
    val Warning by lazy { icon("Warning", "M12 4 21.5 20h-19ZM12 10v4.5", dots = "M12 17.25h.01") }
    val Lock by lazy { icon("Lock", "M6 11h12v9H6ZM8.5 11V8a3.5 3.5 0 0 1 7 0v3") }
    val Key by lazy { icon("Key", circle(8f, 14f, 4f) + "M11 11l8-8M16 6l3 3") }

    // People and personal details
    val Person by lazy { icon("Person", circle(12f, 8f, 4f) + "M4 20c0-5 4-6 8-6s8 1 8 6") }
    val People by lazy {
        icon("People", circle(9f, 9f, 3f) + "M3 19c0-4 3-5 6-5s6 1 6 5M15 6a3 3 0 0 1 0 6M18 19c0-3-1-4-3-5")
    }
    val Mail by lazy { icon("Mail", "M3 6h18v12H3ZM3.5 7 12 13l8.5-6") }
    val Phone by lazy {
        icon(
            "Phone",
            "M8 3.5H5.5A1.5 1.5 0 0 0 4 5.1C4.6 13.2 10.8 19.4 18.9 20a1.5 1.5 0 0 0 1.6-1.5V16l-4-1.5-2 2" +
                "a12 12 0 0 1-5.5-5.5l2-2Z",
        )
    }
    val Place by lazy {
        icon("Place", "M12 21c-4.5-4.6-7-8.2-7-11.5a7 7 0 0 1 14 0c0 3.3-2.5 6.9-7 11.5Z" + circle(12f, 9.5f, 2.5f))
    }
    val Company by lazy { icon("Company", "M5 20V4h10v16M15 9h4v11M3 20h18M8.5 8h3M8.5 12h3M8.5 16h3") }
    val Notes by lazy { icon("Notes", "M5 6h14M5 11h14M5 16h9") }

    /** The app's mark, the magpie (DESIGN.md section 12). Holes stay see-through. */
    val Logo by lazy {
        ImageVector.Builder("Logo", 48.dp, 48.dp, 48f, 48f).addPath(
            pathData = addPathNodes(MAGPIE),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        ).build()
    }
}

/** Body, eye, wing. The same path is in app/src/main/res/drawable/ic_launcher_foreground.xml and ic_splash.xml. */
private const val MAGPIE = "M27 7a11 11 0 0 1 10.6 8L46 19l-8 3c0 10-7 17-17 17h-5L6 45l-4-5 14-14v-8A11 11 0 0 1 27 7Z " +
    "M29.5 14a2.5 2.5 0 1 0 .01 0Z M20 24v9c7 0 11-3.5 11-9Z"

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

private fun icon(
    name: String,
    path: String,
    dots: String? = null,
    dotWidth: Float = 2.5f,
    filled: Boolean = false,
    mirror: Boolean = false,
): ImageVector {
    val ink = SolidColor(Color.Black)
    val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
    if (path.isNotEmpty()) {
        builder.addPath(
            pathData = addPathNodes(path),
            fill = if (filled) ink else null,
            stroke = ink,
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    if (dots != null) {
        builder.addPath(
            pathData = addPathNodes(dots),
            stroke = ink,
            strokeLineWidth = dotWidth,
            strokeLineCap = StrokeCap.Round,
        )
    }
    return builder.build()
}
