package com.client.xvideos.l.net

import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Тело POST /api/v1/picture/list_in_album с порядком картинок, заданным в альбоме. */
internal fun albumPicturesRequest(albumId: Int, page: Int): String = buildJsonObject {
    put("display", "position")
    putJsonArray("filters") {
        addJsonObject {
            put("name", "album_id")
            put("value", albumId.toString())
        }
    }
    put("page", page)
    put("items_per_page", 50)
}.toString()
