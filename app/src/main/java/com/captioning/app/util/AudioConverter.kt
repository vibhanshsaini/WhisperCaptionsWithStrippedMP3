package com.captioning.app.util

import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object AudioConverter {

    private const val TAG = "AudioConverter"
    private const val WAV_HEADER_SIZE = 44

    /**
     * Read a 16kHz mono 16-bit PCM WAV file and convert to FloatArray for Whisper.
     * Each sample is normalized to [-1.0, 1.0].
     */
    fun readWavAsFloatArray(wavFile: File): FloatArray {
        val bytes = FileInputStream(wavFile).use { stream ->
            // Skip WAV header
            stream.skip(WAV_HEADER_SIZE.toLong())
            stream.readBytes()
        }

        val shortBuffer = ByteBuffer.wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()

        val numSamples = shortBuffer.remaining()
        val floatArray = FloatArray(numSamples)

        for (i in 0 until numSamples) {
            floatArray[i] = shortBuffer.get(i).toFloat() / 32768.0f
        }

        Log.i(TAG, "Read WAV: $numSamples samples (${numSamples / 16000.0}s at 16kHz)")
        return floatArray
    }
}
