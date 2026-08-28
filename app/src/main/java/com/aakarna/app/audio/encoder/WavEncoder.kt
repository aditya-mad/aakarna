package com.aakarna.app.audio.encoder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lossless WAV exporter helper. Encapsulates raw PCM data into a RIFF WAVE format.
 */
object WavEncoder {

    suspend fun encodePcmToWav(
        pcmData: ByteArray,
        outputFile: File,
        sampleRate: Int = 16000,
        channelCount: Int = 1,
        bitsPerSample: Int = 16
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            FileOutputStream(outputFile).use { fos ->
                val byteRate = sampleRate * channelCount * bitsPerSample / 8
                val blockAlign = channelCount * bitsPerSample / 8
                val dataSize = pcmData.size
                val totalChunkSize = 36 + dataSize

                val header = ByteBuffer.allocate(44).apply {
                    order(ByteOrder.LITTLE_ENDIAN)
                    // RIFF chunk descriptor
                    put("RIFF".toByteArray())
                    putInt(totalChunkSize)
                    put("WAVE".toByteArray())

                    // "fmt " sub-chunk
                    put("fmt ".toByteArray())
                    putInt(16) // Subchunk1Size for PCM
                    putShort(1) // AudioFormat 1 = PCM
                    putShort(channelCount.toShort())
                    putInt(sampleRate)
                    putInt(byteRate)
                    putShort(blockAlign.toShort())
                    putShort(bitsPerSample.toShort())

                    // "data" sub-chunk
                    put("data".toByteArray())
                    putInt(dataSize)
                }

                fos.write(header.array())
                fos.write(pcmData)
                fos.flush()
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
