package com.captioning.app.whisper

import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WhisperSegment(
    val t0Cs: Long,
    val t1Cs: Long,
    val text: String
)

class WhisperContext private constructor(private var nativePtr: Long) {

    companion object {
        private const val TAG = "WhisperContext"

        init {
            // Load optimized variant first, then fallback to default
            val loaded = try {
                if (Build.SUPPORTED_ABIS[0] == "arm64-v8a") {
                    System.loadLibrary("whisper_v8fp16_va")
                    Log.i(TAG, "Loaded whisper_v8fp16_va (arm64 optimized)")
                    true
                } else if (Build.SUPPORTED_ABIS[0] == "armeabi-v7a") {
                    System.loadLibrary("whisper_vfpv4")
                    Log.i(TAG, "Loaded whisper_vfpv4 (armv7 optimized)")
                    true
                } else false
            } catch (e: UnsatisfiedLinkError) {
                Log.w(TAG, "Optimized variant not available, falling back to default")
                false
            }

            if (!loaded) {
                System.loadLibrary("whisper")
                Log.i(TAG, "Loaded default whisper library")
            }
        }

        // Calling this triggers the companion object's init block, ensuring the library is loaded.
        fun ensureLibraryLoaded() {
            // No-op
        }

        suspend fun createFromFile(modelPath: String): WhisperContext =
            withContext(Dispatchers.IO) {
                Log.i(TAG, "Initializing whisper context from: $modelPath")
                val ptr = WhisperContext(0).nativeInitContext(modelPath)
                require(ptr != 0L) { "Failed to initialize whisper context from $modelPath" }
                Log.i(TAG, "Whisper context created successfully")
                WhisperContext(ptr)
            }
    }

    suspend fun transcribeWithTimestamps(audioSamples: FloatArray, numThreads: Int = 4): List<WhisperSegment> =
        withContext(Dispatchers.Default) {
            require(nativePtr != 0L) { "WhisperContext already released" }
            Log.i(TAG, "Starting transcription of ${audioSamples.size} samples")
            val raw = nativeTranscribe(nativePtr, audioSamples, numThreads)
            Log.i(TAG, "Transcription complete: ${raw.length} chars")
            raw.trim().lines().mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                if (parts.size == 3) {
                    WhisperSegment(
                        t0Cs = parts[0].toLongOrNull() ?: return@mapNotNull null,
                        t1Cs = parts[1].toLongOrNull() ?: return@mapNotNull null,
                        text = parts[2]
                    )
                } else null
            }
        }

    suspend fun transcribe(audioSamples: FloatArray, numThreads: Int = 4): String {
        return transcribeWithTimestamps(audioSamples, numThreads).joinToString(" ") { it.text.trim() }
    }

    fun release() {
        if (nativePtr != 0L) {
            nativeFreeContext(nativePtr)
            nativePtr = 0
            Log.i(TAG, "Context released")
        }
    }

    private external fun nativeInitContext(modelPath: String): Long
    private external fun nativeTranscribe(contextPtr: Long, audioData: FloatArray, numThreads: Int): String
    private external fun nativeFreeContext(contextPtr: Long)
}
