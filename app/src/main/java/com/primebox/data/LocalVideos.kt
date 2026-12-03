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

    /**
     * Copies a content:// video into the app cache and returns the real file.
     *
     * Some MediaStore entries (cloud backed, Telegram, "pending" items) hand back a
     * URI but an empty stream, which is why the player found no MP4 header. Reading
     * through the resolver and writing a local copy fixes that.
     */
    fun materialize(context: Context, uri: String, name: String): java.io.File? = runCatching {
        val dir = java.io.File(context.cacheDir, "device").apply { mkdirs() }
        val out = java.io.File(dir, name.replace('/', '_'))
        if (out.exists() && out.length() > 1024L) return@runCatching out
        context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
            out.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
        } ?: return@runCatching null
        if (out.length() > 1024L) out else null
    }.getOrNull()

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
