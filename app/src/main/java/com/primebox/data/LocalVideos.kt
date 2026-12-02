package com.primebox.data

import android.content.Context
import android.provider.MediaStore

/** Lists the video files saved on the phone, newest first. */
object LocalVideos {

    fun scan(context: Context): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        runCatching {
            val projection = arrayOf(
                MediaStore.Video.Media.DATA,
                MediaStore.Video.Media.DISPLAY_NAME
            )
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(pathCol) ?: continue
                    val name = cursor.getString(nameCol) ?: path.substringAfterLast('/')
                    out.add(path to name)
                }
            }
        }
        return out
    }
}
