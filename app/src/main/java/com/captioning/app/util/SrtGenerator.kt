package com.captioning.app.util

import com.captioning.app.whisper.WhisperSegment

object SrtGenerator {

    fun generate(segments: List<WhisperSegment>): String {
        var index = 0
        return segments.mapNotNull { segment ->
            val text = segment.text.trim()
            if (text.isEmpty()) return@mapNotNull null
            index++
            val startTime = formatSrtTime(segment.t0Cs * 10)
            val endTime = formatSrtTime(segment.t1Cs * 10)
            "$index\n$startTime --> $endTime\n$text"
        }.joinToString("\n\n")
    }

    private fun formatSrtTime(ms: Long): String {
        val hours = ms / 3_600_000
        val minutes = (ms % 3_600_000) / 60_000
        val seconds = (ms % 60_000) / 1_000
        val millis = ms % 1_000
        return "%02d:%02d:%02d,%03d".format(hours, minutes, seconds, millis)
    }
}
