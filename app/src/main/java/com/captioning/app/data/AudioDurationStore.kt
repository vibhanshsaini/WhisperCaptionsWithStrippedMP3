package com.captioning.app.data

import android.content.Context

class AudioDurationStore(context: Context) {
    private val prefs = context.getSharedPreferences("audio_durations", Context.MODE_PRIVATE)

    fun saveDuration(filename: String, durationSeconds: Double) {
        prefs.edit().putFloat(filename, durationSeconds.toFloat()).apply()
    }

    fun getDuration(filename: String): Float? {
        return if (prefs.contains(filename)) prefs.getFloat(filename, 0f) else null
    }

    fun saveSrtDuration(srtFilename: String, durationSeconds: Double) {
        prefs.edit().putFloat("srt:$srtFilename", durationSeconds.toFloat()).apply()
    }

    fun getSrtDuration(srtFilename: String): Float? {
        val key = "srt:$srtFilename"
        return if (prefs.contains(key)) prefs.getFloat(key, 0f) else null
    }
}
