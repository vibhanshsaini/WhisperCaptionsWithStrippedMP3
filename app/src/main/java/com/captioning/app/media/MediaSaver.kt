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

    /**
     * Save an audio file (M4A) to the Music collection in MediaStore.
     * Returns the content URI of the saved file, or null on failure.
     */
    suspend fun saveAudioToGallery(audioFile: File, displayName: String): Uri? =
        withContext(Dispatchers.IO) {
            try {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$displayName.m4a")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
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

                Log.i(TAG, "Audio saved to gallery: $uri")
                uri
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save audio to gallery", e)
                null
            }
        }
}
