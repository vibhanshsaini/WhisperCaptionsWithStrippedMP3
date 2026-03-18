package com.captioning.app.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaSaver(private val context: Context) {

    companion object {
        private const val TAG = "MediaSaver"
    }

    suspend fun saveSrtToDownloads(srtContent: String, displayName: String): Uri? =
        withContext(Dispatchers.IO) {
            try {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "$displayName.srt")
                    put(MediaStore.Downloads.MIME_TYPE, "application/x-subrip")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Downloads.RELATIVE_PATH, "Download/WhisperCaptioning")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                }

                val uri = context.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    contentValues
                ) ?: return@withContext null

                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(srtContent.toByteArray(Charsets.UTF_8))
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(MediaStore.Downloads.IS_PENDING, 0)
                    context.contentResolver.update(uri, contentValues, null, null)
                }

                Log.i(TAG, "SRT saved to downloads: $uri")
                uri
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save SRT", e)
                null
            }
        }

    suspend fun saveAudioToGallery(audioFile: File, displayName: String): Uri? =
        withContext(Dispatchers.IO) {
            try {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$displayName.mp3")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/WhisperCaptioning")
                        put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }
                }

                val uri = context.contentResolver.insert(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    contentValues
                ) ?: return@withContext null

                context.contentResolver.openOutputStream(uri)?.use { output ->
                    audioFile.inputStream().use { input ->
                        input.copyTo(output)
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, contentValues, null, null)
                }

                Log.i(TAG, "MP3 saved to gallery: $uri")
                uri
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save MP3 to gallery", e)
                null
            }
        }
}
