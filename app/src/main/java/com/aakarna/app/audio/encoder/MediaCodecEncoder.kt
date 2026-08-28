package com.aakarna.app.audio.encoder

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Hardware-accelerated AAC audio encoder utilizing Android's MediaCodec & MediaMuxer.
 * Compresses in-memory PCM audio snapshots into standard .m4a files in <800ms.
 */
class MediaCodecEncoder(
    private val sampleRate: Int = 16000,
    private val bitRate: Int = 24000,
    private val channelCount: Int = 1
) {
    companion object {
        private const val TAG = "MediaCodecEncoder"
        private const val TIMEOUT_US = 10000L
        private const val MIME_TYPE = MediaFormat.MIMETYPE_AUDIO_AAC
    }

    /**
     * Encodes a raw 16-bit Mono PCM byte array into a compressed AAC .m4a file.
     */
    suspend fun encodePcmToM4a(pcmData: ByteArray, outputFile: File): Boolean = withContext(Dispatchers.IO) {
        if (pcmData.isEmpty()) {
            Log.e(TAG, "Cannot encode empty PCM data")
            return@withContext false
        }

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createAudioFormat(MIME_TYPE, sampleRate, channelCount).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }

            codec = MediaCodec.createEncoderByType(MIME_TYPE)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var audioTrackIndex = -1

            val bufferInfo = MediaCodec.BufferInfo()
            val inputBufferWrapper = ByteBuffer.wrap(pcmData)
            var isEndOfStream = false
            var totalBytesSubmitted = 0L

            val bytesPerSample = 2 * channelCount

            while (true) {
                // Feed PCM input chunks to MediaCodec
                if (!isEndOfStream) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val codecBuffer = codec.getInputBuffer(inputIndex)
                        if (codecBuffer != null) {
                            codecBuffer.clear()
                            val chunkSize = minOf(codecBuffer.remaining(), inputBufferWrapper.remaining())
                            if (chunkSize > 0) {
                                codecBuffer.put(pcmData, inputBufferWrapper.position(), chunkSize)
                                inputBufferWrapper.position(inputBufferWrapper.position() + chunkSize)

                                // Presentation timestamp in microseconds
                                val presentationTimeUs = (totalBytesSubmitted / bytesPerSample) * 1_000_000L / sampleRate
                                codec.queueInputBuffer(inputIndex, 0, chunkSize, presentationTimeUs, 0)
                                totalBytesSubmitted += chunkSize
                            } else {
                                val presentationTimeUs = (totalBytesSubmitted / bytesPerSample) * 1_000_000L / sampleRate
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    presentationTimeUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                isEndOfStream = true
                            }
                        }
                    }
                }

                // Drain encoded AAC packets from MediaCodec
                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val newFormat = codec.outputFormat
                    audioTrackIndex = muxer.addTrack(newFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (outputIndex >= 0) {
                    val outputBuffer = codec.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && muxerStarted) {
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && bufferInfo.size > 0) {
                            muxer.writeSampleData(audioTrackIndex, outputBuffer, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)

                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        break
                    }
                } else if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (isEndOfStream) {
                        // Wait briefly or break if no more output
                        break
                    }
                }
            }

            true
        } catch (e: Exception) {
            Log.e(TAG, "Encoding failed: ${e.message}", e)
            if (outputFile.exists()) {
                outputFile.delete()
            }
            false
        } finally {
            try {
                codec?.stop()
            } catch (ignored: Exception) {}
            try {
                codec?.release()
            } catch (ignored: Exception) {}
            try {
                if (muxerStarted) {
                    muxer?.stop()
                }
            } catch (ignored: Exception) {}
            try {
                muxer?.release()
            } catch (ignored: Exception) {}
        }
    }
}
