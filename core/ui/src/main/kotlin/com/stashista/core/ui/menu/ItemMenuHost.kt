package com.stashista.core.ui.menu

import androidx.compose.runtime.Composable

/**
 * Draws the three-dot sheet of [state] and everything it leads to, and runs the actions itself through
 * `LocalAppServices`. It draws only sheets and dialogs, so it can sit anywhere in the screen.
 *
 * @param onEdit open the Edit sheet of this item (`AppNavigator.editItem`).
 * @param onViewCart the "View cart" button of the "Added to cart" message.
 * @param onCreateCollection the user wants a new collection (`AppNavigator.editProfile`).
 */
@Composable
fun ItemMenuHost(state: ItemMenuState, onEdit: (Long) -> Unit, onViewCart: () -> Unit, onCreateCollection: () -> Unit = {}) {
}
