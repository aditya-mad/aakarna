package com.aakarna.app

import com.aakarna.app.audio.buffer.ByteArrayRingBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class ByteArrayRingBufferTest {

    @Test
    fun testLinearWriteAndSnapshot() {
        val ringBuffer = ByteArrayRingBuffer(1024)
        val testData = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)

        ringBuffer.write(testData)
        val snapshot = ringBuffer.snapshot()

        assertArrayEquals(testData, snapshot)
        assertEquals(10, ringBuffer.usedBytes)
    }

    @Test
    fun testWrapAroundMaintainsChronologicalOrder() {
        // Buffer capacity of 1024 bytes
        val ringBuffer = ByteArrayRingBuffer(1024)

        // Write 800 bytes of value 1
        val chunk1 = ByteArray(800) { 1 }
        ringBuffer.write(chunk1)

        // Write 600 bytes of value 2 (Total 1400 bytes, exceeds 1024, causes wrap-around)
        val chunk2 = ByteArray(600) { 2 }
        ringBuffer.write(chunk2)

        val snapshot = ringBuffer.snapshot()
        assertEquals(1024, snapshot.size)

        // Oldest 424 bytes should be from chunk1 (value 1)
        // Newest 600 bytes should be from chunk2 (value 2)
        for (i in 0 until 424) {
            assertEquals("Index $i should be 1", 1.toByte(), snapshot[i])
        }
        for (i in 424 until 1024) {
            assertEquals("Index $i should be 2", 2.toByte(), snapshot[i])
        }
    }

    @Test
    fun testBufferResizePreservesRecentAudio() {
        val ringBuffer = ByteArrayRingBuffer(1024)

        // Fill with numbers 0..99 repeating
        val data = ByteArray(1024) { (it % 100).toByte() }
        ringBuffer.write(data)

        // Resize down to 2048
        ringBuffer.resize(2048)
        assertEquals(2048, ringBuffer.capacity)
        var snapshot = ringBuffer.snapshot()
        assertEquals(1024, snapshot.size)

        // Resize down to 1024 (minimum)
        ringBuffer.resize(1024)
        snapshot = ringBuffer.snapshot()
        assertEquals(1024, snapshot.size)
    }

    @Test
    fun testConcurrentReadWrite() {
        val ringBuffer = ByteArrayRingBuffer(4096)
        val writeThreads = mutableListOf<Thread>()

        for (t in 0 until 4) {
            writeThreads.add(
                thread {
                    val chunk = ByteArray(256) { t.toByte() }
                    for (i in 0 until 50) {
                        ringBuffer.write(chunk)
                        Thread.sleep(2)
                    }
                }
            )
        }

        var readCount = 0
        val readThread = thread {
            while (readCount < 50) {
                val snap = ringBuffer.snapshot()
                assertTrue(snap.size <= 4096)
                readCount++
                Thread.sleep(3)
            }
        }

        writeThreads.forEach { it.join() }
        readThread.join()

        val finalSnapshot = ringBuffer.snapshot()
        assertTrue(finalSnapshot.isNotEmpty())
    }
}
