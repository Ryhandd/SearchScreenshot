package com.ryhandd.searchscreenshot.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import com.ryhandd.searchscreenshot.core.Kind

/** A screenshot in the list. [id] is its media store id, and [star] marks the favourites. */
data class Shot(
    val id: Long,
    val name: String,
    val taken: Long,
    val width: Int,
    val height: Int,
    val size: Long,
    val kinds: Set<Kind>,
    val star: Boolean,
) {
    val uri: Uri get() = uriOf(id)

    companion object {
        fun uriOf(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    }
}

/** What the media store tells about a screenshot before its text is read. */
data class Found(
    val id: Long,
    val name: String,
    val taken: Long,
    val modified: Long,
    val size: Long,
    val width: Int,
    val height: Int,
)
