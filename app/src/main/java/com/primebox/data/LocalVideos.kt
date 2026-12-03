package com.primebox.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore

/**
 * Lists the video files saved on the phone, newest first.
 *
 * Returns `content://` URIs, not file paths: from Android 10 the DATA column points at
 * a path the app is not allowed to open, which is why playback failed with an
 * unreadable 0 MB file.
 */
object LocalVideos {

    fun scan(context: Context): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        runCatching {
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME
            )
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Video $id"
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id
                    ).toString()
                    out.add(uri to name)
                }
            }
        }
        return out
    }
}
