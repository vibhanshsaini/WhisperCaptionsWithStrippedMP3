package com.captioning.app.media

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class Mp3Encoder {

    companion object {
        private const val TAG = "Mp3Encoder"
        init {
            // The JNI code for Mp3Encoder is built into the same library as Whisper.
            // Delegate to WhisperContext to load the correct ABI-specific variant.
            com.captioning.app.whisper.WhisperContext.ensureLibraryLoaded()
        }
    }

    suspend fun encode(
        pcmData: ShortArray,
        sampleRate: Int,
        channels: Int,
        bitrate: Int,
        outputFile: File
    ): Boolean = withContext(Dispatchers.Default) {
        Log.i(TAG, "Encoding ${pcmData.size} samples to MP3 ($sampleRate Hz, $channels ch, $bitrate kbps)")

        val mp3Bytes = nativeEncode(pcmData, sampleRate, channels, bitrate)
        if (mp3Bytes == null || mp3Bytes.isEmpty()) {
            Log.e(TAG, "MP3 encoding returned no data")
            return@withContext false
        }

        FileOutputStream(outputFile).use { it.write(mp3Bytes) }
        Log.i(TAG, "MP3 written: ${outputFile.absolutePath} (${mp3Bytes.size} bytes)")
        true
    }

    private external fun nativeEncode(
        pcmData: ShortArray,
        sampleRate: Int,
        channels: Int,
        bitrate: Int
    ): ByteArray?
}
