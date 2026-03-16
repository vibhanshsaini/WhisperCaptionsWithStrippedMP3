package com.captioning.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioExtractor(private val context: Context) {

    companion object {
        private const val TAG = "AudioExtractor"
        private const val WHISPER_SAMPLE_RATE = 16000
        private const val TIMEOUT_US = 10_000L
    }

    /**
     * Extract audio track from video and save as M4A (AAC).
     * Uses MediaExtractor + MediaMuxer (remux only — no re-encoding, very fast).
     * Returns the output file, or null on failure.
     */
    suspend fun extractAudio(videoUri: Uri): File? = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            val fd = context.contentResolver.openFileDescriptor(videoUri, "r")
                ?: return@withContext null
            extractor.setDataSource(fd.fileDescriptor)
            fd.close()

            val audioTrackIndex = findAudioTrack(extractor)
            if (audioTrackIndex < 0) {
                Log.e(TAG, "No audio track found in video")
                return@withContext null
            }

            extractor.selectTrack(audioTrackIndex)
            val audioFormat = extractor.getTrackFormat(audioTrackIndex)
            Log.i(TAG, "Audio format: $audioFormat")

            val outputFile = File(context.cacheDir, "extracted_audio_${System.currentTimeMillis()}.m4a")

            val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val bufferSize = 1024 * 1024 // 1 MB
            val buffer = ByteBuffer.allocate(bufferSize)
            val bufferInfo = MediaCodec.BufferInfo()

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime
                bufferInfo.flags = extractor.sampleFlags

                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                extractor.advance()
            }

            muxer.stop()
            muxer.release()

            Log.i(TAG, "Audio extracted: ${outputFile.absolutePath} (${outputFile.length()} bytes)")
            outputFile
        } catch (e: Exception) {
            Log.e(TAG, "Audio extraction failed", e)
            null
        } finally {
            extractor.release()
        }
    }

    /**
     * Decode audio from video to 16kHz mono 16-bit PCM WAV for Whisper.
     * Uses MediaExtractor + MediaCodec to decode, then resamples.
     */
    suspend fun convertToWhisperWav(videoUri: Uri): File? = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            val fd = context.contentResolver.openFileDescriptor(videoUri, "r")
                ?: return@withContext null
            extractor.setDataSource(fd.fileDescriptor)
            fd.close()

            val audioTrackIndex = findAudioTrack(extractor)
            if (audioTrackIndex < 0) {
                Log.e(TAG, "No audio track found")
                return@withContext null
            }

            extractor.selectTrack(audioTrackIndex)
            val format = extractor.getTrackFormat(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext null
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            Log.i(TAG, "Decoding audio: mime=$mime, rate=$sampleRate, channels=$channelCount")

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            // Decode all audio to PCM
            val pcmData = decodeAudioToPcm(extractor, codec)
            codec.stop()
            codec.release()

            if (pcmData.isEmpty()) {
                Log.e(TAG, "No PCM data decoded")
                return@withContext null
            }

            Log.i(TAG, "Decoded ${pcmData.size} PCM samples")

            // Convert to mono if stereo
            val monoData = if (channelCount > 1) stereoToMono(pcmData, channelCount) else pcmData

            // Resample to 16kHz if needed
            val resampledData = if (sampleRate != WHISPER_SAMPLE_RATE) {
                resample(monoData, sampleRate, WHISPER_SAMPLE_RATE)
            } else {
                monoData
            }

            // Write WAV file
            val wavFile = File(context.cacheDir, "whisper_input_${System.currentTimeMillis()}.wav")
            writeWavFile(wavFile, resampledData, WHISPER_SAMPLE_RATE, 1)

            Log.i(TAG, "WAV created: ${wavFile.absolutePath} (${resampledData.size} samples, ${resampledData.size / WHISPER_SAMPLE_RATE.toFloat()}s)")
            wavFile
        } catch (e: Exception) {
            Log.e(TAG, "WAV conversion failed", e)
            null
        } finally {
            extractor.release()
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith("audio/") == true) return i
        }
        return -1
    }

    private fun decodeAudioToPcm(extractor: MediaExtractor, codec: MediaCodec): ShortArray {
        val pcmChunks = mutableListOf<ShortArray>()
        val bufferInfo = MediaCodec.BufferInfo()
        var inputDone = false

        while (true) {
            // Feed input
            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inputIndex >= 0) {
                    val inputBuffer = codec.getInputBuffer(inputIndex)!!
                    val sampleSize = extractor.readSampleData(inputBuffer, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            // Drain output
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            if (outputIndex >= 0) {
                if (bufferInfo.size > 0) {
                    val outputBuffer = codec.getOutputBuffer(outputIndex)!!
                    outputBuffer.position(bufferInfo.offset)
                    outputBuffer.limit(bufferInfo.offset + bufferInfo.size)

                    val shortBuffer = outputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val shorts = ShortArray(shortBuffer.remaining())
                    shortBuffer.get(shorts)
                    pcmChunks.add(shorts)
                }
                codec.releaseOutputBuffer(outputIndex, false)

                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    break
                }
            } else if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                // Give it one more try then exit
                val retryIndex = codec.dequeueOutputBuffer(bufferInfo, 100_000L)
                if (retryIndex < 0) break
                if (retryIndex >= 0) {
                    if (bufferInfo.size > 0) {
                        val outputBuffer = codec.getOutputBuffer(retryIndex)!!
                        outputBuffer.position(bufferInfo.offset)
                        outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuffer = outputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val shorts = ShortArray(shortBuffer.remaining())
                        shortBuffer.get(shorts)
                        pcmChunks.add(shorts)
                    }
                    codec.releaseOutputBuffer(retryIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }

        // Merge all chunks
        val totalSize = pcmChunks.sumOf { it.size }
        val result = ShortArray(totalSize)
        var offset = 0
        for (chunk in pcmChunks) {
            chunk.copyInto(result, offset)
            offset += chunk.size
        }
        return result
    }

    private fun stereoToMono(stereo: ShortArray, channelCount: Int): ShortArray {
        val monoSize = stereo.size / channelCount
        val mono = ShortArray(monoSize)
        for (i in 0 until monoSize) {
            var sum = 0L
            for (ch in 0 until channelCount) {
                sum += stereo[i * channelCount + ch]
            }
            mono[i] = (sum / channelCount).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return mono
    }

    private fun resample(input: ShortArray, inputRate: Int, outputRate: Int): ShortArray {
        if (inputRate == outputRate) return input
        val ratio = inputRate.toDouble() / outputRate.toDouble()
        val outputSize = (input.size / ratio).toInt()
        val output = ShortArray(outputSize)
        for (i in 0 until outputSize) {
            val srcPos = i * ratio
            val srcIndex = srcPos.toInt()
            val frac = srcPos - srcIndex
            if (srcIndex + 1 < input.size) {
                // Linear interpolation
                val sample = input[srcIndex] * (1.0 - frac) + input[srcIndex + 1] * frac
                output[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            } else if (srcIndex < input.size) {
                output[i] = input[srcIndex]
            }
        }
        return output
    }

    private fun writeWavFile(file: File, samples: ShortArray, sampleRate: Int, channels: Int) {
        val bitsPerSample = 16
        val dataSize = samples.size * 2 // 2 bytes per short
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8

        FileOutputStream(file).use { fos ->
            val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)

            // WAV header
            buffer.put("RIFF".toByteArray())
            buffer.putInt(36 + dataSize)
            buffer.put("WAVE".toByteArray())

            // fmt chunk
            buffer.put("fmt ".toByteArray())
            buffer.putInt(16) // chunk size
            buffer.putShort(1) // PCM format
            buffer.putShort(channels.toShort())
            buffer.putInt(sampleRate)
            buffer.putInt(byteRate)
            buffer.putShort(blockAlign.toShort())
            buffer.putShort(bitsPerSample.toShort())

            // data chunk
            buffer.put("data".toByteArray())
            buffer.putInt(dataSize)
            for (sample in samples) {
                buffer.putShort(sample)
            }

            fos.write(buffer.array())
        }
    }
}
