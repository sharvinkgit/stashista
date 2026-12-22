package com.stashista.feature.cart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Load
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.menu.rememberItemMenuState
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.TimeZone
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark, normal and 2x text. Record with
 * `./gradlew :feature:cart:recordRoborazziDebug -Proborazzi.test.verify=false`. Same tolerance as :core:ui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-mdpi")
class CartScreenshotTest {
    // Order dates are printed in the default time zone; pin it so the PC and CI (UTC) draw the same picture.
    private val zone = TimeZone.getDefault()
    @Before fun pinZone() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    @After fun restoreZone() = TimeZone.setDefault(zone)

    private val cart = cartState(sampleCart)
    private val orders = Load.Ready(sampleOrders)

    @Test fun cart_light_1x() = shot("cart", false, 1f) { Cart() }
    @Test fun cart_dark_1x() = shot("cart", true, 1f) { Cart() }
    @Test fun cart_light_2x() = shot("cart", false, 2f) { Cart() }
    @Test fun cart_dark_2x() = shot("cart", true, 2f) { Cart() }

    @Test fun checkout_light_1x() = shot("checkout", false, 1f) { Cart(checkout = true) }
    @Test fun checkout_dark_1x() = shot("checkout", true, 1f) { Cart(checkout = true) }

    @Test fun empty_light_1x() = shot("empty", false, 1f) { Cart(cartState(emptyList())) }
    @Test fun empty_dark_1x() = shot("empty", true, 1f) { Cart(cartState(emptyList())) }

    @Test fun selecting_light_1x() = shot("selecting", false, 1f) { Cart(ticked = 2L) }
    @Test fun selecting_dark_1x() = shot("selecting", true, 1f) { Cart(ticked = 2L) }

    @Test fun orders_light_1x() = shot("orders", false, 1f) { Orders() }
    @Test fun orders_dark_1x() = shot("orders", true, 1f) { Orders() }
    @Test fun orders_light_2x() = shot("orders", false, 2f) { Orders() }
    @Test fun orders_dark_2x() = shot("orders", true, 2f) { Orders() }

    @Composable
    private fun Cart(state: com.stashista.core.model.CartState = cart, ticked: Long? = null, checkout: Boolean = false) =
        CartContent(
            state, null, SilentActions, {}, {}, {},
            menu = rememberItemMenuState().also { menu -> ticked?.let { LaunchedEffect(Unit) { menu.select(it) } } },
            startWithCheckout = checkout,
        )

    @Composable
    private fun Orders() = OrdersContent(orders, null, SilentActions, {}, {})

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
            CompositionLocalProvider(LocalAppServices provides FakeAppServices()) { StashistaTheme(darkTheme = dark) {
                Box(Modifier.width(360.dp).height(720.dp).background(StashistaTheme.colors.background)) { content() }
            } }
        }
    }
}
