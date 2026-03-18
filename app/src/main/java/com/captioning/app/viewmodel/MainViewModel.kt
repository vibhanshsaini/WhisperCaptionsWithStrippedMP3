package com.captioning.app.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.captioning.app.data.AudioDurationStore
import com.captioning.app.data.MediaRepository
import com.captioning.app.media.AudioExtractor
import com.captioning.app.media.MediaSaver
import com.captioning.app.media.VideoRecorder
import com.captioning.app.util.AudioConverter
import com.captioning.app.util.SrtGenerator
import com.captioning.app.whisper.WhisperContext
import com.captioning.app.whisper.WhisperModelManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

sealed class UiState {
    data object ModelDownloading : UiState()
    data object Idle : UiState()
    data object Recording : UiState()
    data class Processing(val step: String) : UiState()
    data class Done(val transcript: String) : UiState()
    data class Error(val message: String) : UiState()
    data object MediaBrowser : UiState()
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
    val audioDurationStore = AudioDurationStore(context)
    val mediaRepository = MediaRepository(context)

    private var whisperContext: WhisperContext? = null

    init {
        ensureModelReady()
    }

    private fun ensureModelReady() {
        if (modelManager.isModelReady) return

        _uiState.value = UiState.ModelDownloading
        viewModelScope.launch {
            val success = modelManager.ensureModelAvailable()
            _uiState.value = if (success) UiState.Idle
            else UiState.Error("Failed to download Whisper model. Check your internet connection.")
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
                        // Delay to let MediaStore flush the file before we read it
                        viewModelScope.launch {
                            delay(500)
                            processVideo(uri)
                        }
                    }
                }
                is VideoRecordEvent.Status -> {}
            }
        }
    }

    fun stopRecording() {
        videoRecorder.stopRecording()
        _uiState.value = UiState.Processing("Saving video...")
    }

    private fun processVideo(videoUri: Uri) {
        viewModelScope.launch {
            var mp3TempFile: File? = null
            var wavTempFile: File? = null

            try {
                // Extract timestamp from video filename for unified naming
                val videoName = getDisplayName(videoUri)
                val sessionTimestamp = videoName
                    ?.substringAfter("VID_", "")
                    ?.substringBefore(".")
                    ?.takeIf { it.isNotEmpty() }
                    ?: SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                        .format(System.currentTimeMillis())

                val mp3StartTime = System.currentTimeMillis()

                // Step 1: Decode audio to PCM (one-time decode)
                _uiState.value = UiState.Processing("Decoding audio...")
                val decoded = audioExtractor.decodeAudioFromVideo(videoUri)
                    ?: throw Exception("Failed to decode audio from video")

                // Step 2: Encode PCM to MP3
                _uiState.value = UiState.Processing("Encoding MP3...")
                mp3TempFile = File(context.cacheDir, "encoded_${System.currentTimeMillis()}.mp3")
                val mp3Success = audioExtractor.encodePcmToMp3(decoded, mp3TempFile)
                if (!mp3Success) throw Exception("Failed to encode MP3")

                // Step 3: Save MP3 to gallery
                _uiState.value = UiState.Processing("Saving MP3...")
                val audioFileName = "AUD_$sessionTimestamp.mp3"
                mediaSaver.saveAudioToGallery(mp3TempFile, "AUD_$sessionTimestamp")

                val mp3DurationSec = (System.currentTimeMillis() - mp3StartTime) / 1000.0
                audioDurationStore.saveDuration(audioFileName, mp3DurationSec)
                Log.i(TAG, "MP3 extraction took ${mp3DurationSec}s")

                // Step 4: Convert PCM to 16kHz WAV for Whisper
                val srtStartTime = System.currentTimeMillis()
                _uiState.value = UiState.Processing("Preparing for transcription...")
                wavTempFile = audioExtractor.convertPcmToWhisperWav(decoded)
                    ?: throw Exception("Failed to create WAV for Whisper")

                // Step 5: Load Whisper model if needed
                if (whisperContext == null) {
                    _uiState.value = UiState.Processing("Loading Whisper model...")
                    whisperContext = WhisperContext.createFromFile(modelManager.modelPath)
                }

                // Step 6: Transcribe with timestamps
                _uiState.value = UiState.Processing("Transcribing with Whisper...")
                val audioSamples = AudioConverter.readWavAsFloatArray(wavTempFile)
                val segments = whisperContext!!.transcribeWithTimestamps(audioSamples)

                // Step 7: Generate and save SRT
                _uiState.value = UiState.Processing("Saving subtitles...")
                val srtContent = SrtGenerator.generate(segments)
                val srtFileName = "CAP_$sessionTimestamp.srt"
                mediaSaver.saveSrtToDownloads(srtContent, "CAP_$sessionTimestamp")

                val srtDurationSec = (System.currentTimeMillis() - srtStartTime) / 1000.0
                audioDurationStore.saveSrtDuration(srtFileName, srtDurationSec)
                Log.i(TAG, "SRT generation took ${srtDurationSec}s")

                val transcript = segments.joinToString(" ") { it.text.trim() }
                _uiState.value = UiState.Done(transcript)
                Log.i(TAG, "Pipeline complete. Transcript: ${transcript.take(100)}...")

            } catch (e: Exception) {
                Log.e(TAG, "Processing failed", e)
                _uiState.value = UiState.Error("Processing failed: ${e.message}")
            } finally {
                mp3TempFile?.delete()
                wavTempFile?.delete()
            }
        }
    }

    private fun getDisplayName(uri: Uri): String? {
        val projection = arrayOf(MediaStore.Video.Media.DISPLAY_NAME)
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(0)
            }
        }
        return null
    }

    fun showMedia() {
        _uiState.value = UiState.MediaBrowser
    }

    fun reset() {
        _uiState.value = if (modelManager.isModelReady) UiState.Idle else UiState.ModelDownloading
        if (!modelManager.isModelReady) ensureModelReady()
    }

    override fun onCleared() {
        super.onCleared()
        whisperContext?.release()
        whisperContext = null
    }
}
