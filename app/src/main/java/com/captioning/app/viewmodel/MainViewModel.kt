package com.captioning.app.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.captioning.app.media.AudioExtractor
import com.captioning.app.media.MediaSaver
import com.captioning.app.media.VideoRecorder
import com.captioning.app.util.AudioConverter
import com.captioning.app.whisper.WhisperContext
import com.captioning.app.whisper.WhisperModelManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

sealed class UiState {
    data object ModelDownloading : UiState()
    data object Idle : UiState()
    data object Recording : UiState()
    data class Processing(val step: String) : UiState()
    data class Done(val transcript: String) : UiState()
    data class Error(val message: String) : UiState()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "MainViewModel"
    }

    private val context = application.applicationContext

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState

    private val modelManager = WhisperModelManager(context)
    val downloadProgress: StateFlow<Float> = modelManager.downloadProgress

    private val videoRecorder = VideoRecorder(context)
    private val audioExtractor = AudioExtractor(context)
    private val mediaSaver = MediaSaver(context)

    private var whisperContext: WhisperContext? = null
    private var lastVideoUri: Uri? = null

    init {
        ensureModelReady()
    }

    private fun ensureModelReady() {
        if (modelManager.isModelReady) return

        _uiState.value = UiState.ModelDownloading
        viewModelScope.launch {
            val success = modelManager.ensureModelAvailable()
            if (success) {
                _uiState.value = UiState.Idle
            } else {
                _uiState.value = UiState.Error("Failed to download Whisper model. Check your internet connection.")
            }
        }
    }

    fun startRecording(videoCapture: VideoCapture<Recorder>) {
        _uiState.value = UiState.Recording

        videoRecorder.startRecording(videoCapture) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> {
                    if (event.hasError()) {
                        Log.e(TAG, "Video recording error: ${event.error}")
                        _uiState.value = UiState.Error("Recording failed: ${event.cause?.message ?: "Unknown error"}")
                    } else {
                        val uri = event.outputResults.outputUri
                        Log.i(TAG, "Video saved: $uri")
                        lastVideoUri = uri
                        processVideo(uri)
                    }
                }
                is VideoRecordEvent.Status -> {
                    // Recording in progress
                }
            }
        }
    }

    fun stopRecording() {
        videoRecorder.stopRecording()
        _uiState.value = UiState.Processing("Saving video...")
    }

    private fun processVideo(videoUri: Uri) {
        viewModelScope.launch {
            try {
                // Step 1: Extract audio track (M4A) from video
                _uiState.value = UiState.Processing("Extracting audio...")
                val audioFile = audioExtractor.extractAudio(videoUri)
                    ?: throw Exception("Failed to extract audio from video")

                // Step 2: Save audio to gallery
                _uiState.value = UiState.Processing("Saving audio to gallery...")
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                    .format(System.currentTimeMillis())
                mediaSaver.saveAudioToGallery(audioFile, "AUD_$timestamp")

                // Step 3: Decode + resample to 16kHz mono WAV for Whisper
                _uiState.value = UiState.Processing("Preparing audio for transcription...")
                val wavFile = audioExtractor.convertToWhisperWav(videoUri)
                    ?: throw Exception("Failed to convert audio to WAV")

                // Step 4: Load Whisper model if needed
                if (whisperContext == null) {
                    _uiState.value = UiState.Processing("Loading Whisper model...")
                    whisperContext = WhisperContext.createFromFile(modelManager.modelPath)
                }

                // Step 5: Transcribe
                _uiState.value = UiState.Processing("Transcribing with Whisper...")
                val audioSamples = AudioConverter.readWavAsFloatArray(wavFile)
                val transcript = whisperContext!!.transcribe(audioSamples)

                // Clean up temp files
                audioFile.delete()
                wavFile.delete()

                _uiState.value = UiState.Done(transcript)
                Log.i(TAG, "Pipeline complete. Transcript: ${transcript.take(100)}...")

            } catch (e: Exception) {
                Log.e(TAG, "Processing failed", e)
                _uiState.value = UiState.Error("Processing failed: ${e.message}")
            }
        }
    }

    fun reset() {
        lastVideoUri = null
        _uiState.value = if (modelManager.isModelReady) UiState.Idle else UiState.ModelDownloading
        if (!modelManager.isModelReady) ensureModelReady()
    }

    override fun onCleared() {
        super.onCleared()
        whisperContext?.release()
        whisperContext = null
    }
}
