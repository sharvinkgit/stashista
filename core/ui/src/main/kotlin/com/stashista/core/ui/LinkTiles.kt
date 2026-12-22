package com.stashista.core.ui

import com.stashista.core.model.LinkItem
import com.stashista.core.model.SiteNames

internal fun LinkItem.siteName(): String = SiteNames.nameOf(domain)
