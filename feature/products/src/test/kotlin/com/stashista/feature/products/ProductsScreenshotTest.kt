package com.stashista.feature.products

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Load
import com.stashista.core.model.ProductsState
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark, normal and 2x text. Record with
 * `./gradlew :feature:products:recordRoborazziDebug -Proborazzi.test.verify=false`. Same tolerance as :core:ui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-mdpi")
class ProductsScreenshotTest {
    private val ready = sampleView()
    private val empty = ProductsView(ProductsState(products = Load.Ready(emptyList())))

    @Test fun products_light_1x() = shot("products", false, 1f) { Screen(ready) }
    @Test fun products_dark_1x() = shot("products", true, 1f) { Screen(ready) }
    @Test fun products_light_2x() = shot("products", false, 2f) { Screen(ready) }
    @Test fun products_dark_2x() = shot("products", true, 2f) { Screen(ready) }

    @Test fun price_light_1x() = shot("price", false, 1f) { Screen(ready, price = true) }
    @Test fun price_dark_1x() = shot("price", true, 1f) { Screen(ready, price = true) }
    @Test fun price_light_2x() = shot("price", false, 2f) { Screen(ready, price = true) }
    @Test fun price_dark_2x() = shot("price", true, 2f) { Screen(ready, price = true) }

    @Test fun empty_light_1x() = shot("empty", false, 1f) { Screen(empty) }
    @Test fun empty_dark_1x() = shot("empty", true, 1f) { Screen(empty) }
    @Test fun empty_light_2x() = shot("empty", false, 2f) { Screen(empty) }
    @Test fun empty_dark_2x() = shot("empty", true, 2f) { Screen(empty) }

    @Test fun selecting_light_1x() = shot("selecting", false, 1f) { Screen(ready, SelectionState(setOf(2L))) }
    @Test fun selecting_dark_1x() = shot("selecting", true, 1f) { Screen(ready, SelectionState(setOf(2L))) }
    @Test fun selecting_light_2x() = shot("selecting", false, 2f) { Screen(ready, SelectionState(setOf(2L))) }
    @Test fun selecting_dark_2x() = shot("selecting", true, 2f) { Screen(ready, SelectionState(setOf(2L))) }

    @Composable
    private fun Screen(view: ProductsView, selection: SelectionState? = null, price: Boolean = false) =
        ProductsContent(view, selection, SourceAbility.entries.toSet(), emptyList(), null, SilentActions, {}, startWithPriceOpen = price)

    private fun shot(name: String, dark: Boolean, scale: Float, content: @Composable () -> Unit) = captureRoboImage(
        filePath = "src/test/screenshots/${name}_${if (dark) "dark" else "light"}_${scale.toInt()}x.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
            StashistaTheme(darkTheme = dark) {
                Box(Modifier.width(360.dp).height(720.dp).background(StashistaTheme.colors.background)) { content() }
            }
        }
    }
}
