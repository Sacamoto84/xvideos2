package com.client.xvideos.n.ui.model

import com.client.xvideos.n.model.NAlbumFilter

internal val NAlbumFilter.hasValidPageRange: Boolean
    get() = minPages != 0 && maxPages != 0 && (minPages ?: 1) <= (maxPages ?: Int.MAX_VALUE)
