package com.stashista.core.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.ui.avatar.UserAvatar
import com.stashista.core.ui.avatar.avatarRecipeOf

/** The person's picture inside [AppHeader]'s ring, or a person mark while nothing is set. Silent for TalkBack. */
@Composable
fun HeaderPicture(user: AppSettings?) {
    if (user?.username == null && user?.photoFile == null && user?.avatar == null) {
        Icon(StashistaIcons.Person, null, Modifier.size(Sizes.headerIcon), tint = StashistaTheme.colors.text)
    } else {
        Box(Modifier.clearAndSetSemantics {}) {
            UserAvatar(user.photoFile, avatarRecipeOf(user.avatar), user.username.orEmpty(), Sizes.avatar)
        }
    }
}
