package com.aakarna.app.audio.buffer

/**
 * Thread-safe in-memory circular byte ring-buffer for raw PCM audio.
 * Provides O(1) continuous streaming writes without reallocation and
 * extracts linearly ordered audio snapshots (oldest to newest) on demand.
 */
class ByteArrayRingBuffer(initialCapacityBytes: Int) {
    @Volatile
    private var buffer = ByteArray(maxOf(initialCapacityBytes, 1024))
    private var writeHead = 0
    private var isWrapped = false
    private val lock = Any()

    val capacity: Int
        get() = synchronized(lock) { buffer.size }

    val usedBytes: Int
        get() = synchronized(lock) {
            if (isWrapped) buffer.size else writeHead
        }

    val fillFraction: Float
        get() = synchronized(lock) {
            if (buffer.isEmpty()) 0f
            else (if (isWrapped) 1.0f else writeHead.toFloat() / buffer.size)
        }

    /**
     * Appends a chunk of PCM audio data into the circular buffer.
     */
    fun write(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        if (length <= 0 || offset < 0 || offset + length > data.size) return

        synchronized(lock) {
            var bytesWritten = 0
            while (bytesWritten < length) {
                val spaceUntilEnd = buffer.size - writeHead
                val bytesToCopy = minOf(length - bytesWritten, spaceUntilEnd)
                System.arraycopy(data, offset + bytesWritten, buffer, writeHead, bytesToCopy)

                writeHead += bytesToCopy
                bytesWritten += bytesToCopy

                if (writeHead >= buffer.size) {
                    writeHead = 0
                    isWrapped = true
                }
            }
        }
    }

    /**
     * Extracts a continuous linear snapshot of the currently buffered audio,
     * ordered chronologically from oldest sample to newest sample.
     */
    fun snapshot(): ByteArray {
        synchronized(lock) {
            val totalSize = if (isWrapped) buffer.size else writeHead
            val result = ByteArray(totalSize)
            if (totalSize == 0) return result

            if (!isWrapped) {
                System.arraycopy(buffer, 0, result, 0, writeHead)
            } else {
                val tailLength = buffer.size - writeHead
                // First copy the older chunk (from writeHead to end of buffer)
                System.arraycopy(buffer, writeHead, result, 0, tailLength)
                // Then copy the newer chunk (from 0 to writeHead)
                System.arraycopy(buffer, 0, result, tailLength, writeHead)
            }
            return result
        }
    }

    /**
     * Dynamically resizes the buffer capacity while preserving the most recent audio samples.
     */
    fun resize(newCapacityBytes: Int) {
        val targetCapacity = maxOf(newCapacityBytes, 1024)
        synchronized(lock) {
            if (targetCapacity == buffer.size) return

            val currentData = snapshot()
            val newBuffer = ByteArray(targetCapacity)
            val bytesToKeep = minOf(currentData.size, targetCapacity)
            val startOffset = currentData.size - bytesToKeep

            if (bytesToKeep > 0) {
                System.arraycopy(currentData, startOffset, newBuffer, 0, bytesToKeep)
            }

            buffer = newBuffer
            writeHead = if (bytesToKeep >= targetCapacity) 0 else bytesToKeep
            isWrapped = bytesToKeep >= targetCapacity
        }
    }

    /**
     * Clears buffer content and resets write heads.
     */
    fun clear() {
        synchronized(lock) {
            writeHead = 0
            isWrapped = false
        }
    }
}
