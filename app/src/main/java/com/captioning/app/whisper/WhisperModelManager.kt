package com.captioning.app.whisper

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class WhisperModelManager(private val context: Context) {

    companion object {
        private const val TAG = "WhisperModelManager"
        private const val MODEL_FILENAME = "ggml-base.bin"
        private const val MODEL_URL =
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin"
        private const val MODEL_SIZE_BYTES = 147_951_465L // ~148 MB
    }

    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    private val modelFile = File(modelsDir, MODEL_FILENAME)

    private val _downloadProgress = MutableStateFlow(0f)
    val downloadProgress: StateFlow<Float> = _downloadProgress

    val isModelReady: Boolean get() = modelFile.exists() && modelFile.length() > 0

    val modelPath: String get() = modelFile.absolutePath

    suspend fun ensureModelAvailable(): Boolean {
        if (isModelReady) {
            Log.i(TAG, "Model already available at ${modelFile.absolutePath}")
            return true
        }
        return downloadModel()
    }

    private suspend fun downloadModel(): Boolean = withContext(Dispatchers.IO) {
        Log.i(TAG, "Downloading model from $MODEL_URL")
        _downloadProgress.value = 0f

        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .build()

        val request = Request.Builder()
            .url(MODEL_URL)
            .build()

        try {
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                Log.e(TAG, "Download failed: ${response.code}")
                return@withContext false
            }

            val body = response.body ?: return@withContext false
            val contentLength = body.contentLength().let {
                if (it > 0) it else MODEL_SIZE_BYTES
            }

            val tempFile = File(modelsDir, "$MODEL_FILENAME.tmp")
            var bytesRead = 0L

            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        bytesRead += read
                        _downloadProgress.value = (bytesRead.toFloat() / contentLength).coerceIn(0f, 1f)
                    }
                }
            }

            // Rename temp file to final
            tempFile.renameTo(modelFile)
            _downloadProgress.value = 1f
            Log.i(TAG, "Model downloaded successfully: ${modelFile.length()} bytes")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Download error", e)
            _downloadProgress.value = 0f
            // Clean up partial download
            File(modelsDir, "$MODEL_FILENAME.tmp").delete()
            false
        }
    }
}
