package com.stashista.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource

/**
 * The tree on its yellow tile, the author's own artwork (also what a saved item drops into). PNG, because its
 * shadow and mask do not convert to a vector. Decorative: give the text beside it, not the picture, to TalkBack.
 */
@Composable
fun StashistaLogo(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.theva_tree), contentDescription = null, modifier = modifier)
}
