package com.example.callapp

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MixRecorder(private val file: File) {
    private val mic = LinkedBlockingQueue<ShortArray>()
    private val remote = LinkedBlockingQueue<ShortArray>()
    @Volatile private var running = false
    private var worker: Thread? = null
    private var total = 0

    private fun toShorts(b: ByteArray): ShortArray {
        val s = ShortArray(b.size / 2)
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s)
        return s
    }

    fun addMic(b: ByteArray) { if (running) mic.put(toShorts(b)) }
    fun addRemote(b: ByteArray) { if (running) remote.put(toShorts(b)) }

    fun start() {
        if (running) return
        running = true
        worker = thread {
            RandomAccessFile(file, "rw").use { out ->
                out.write(ByteArray(44))
                while (running || mic.isNotEmpty() || remote.isNotEmpty()) {
                    val a = mic.poll(20, TimeUnit.MILLISECONDS)
                    val b = remote.poll()
                    if (a == null && b == null) continue
                    val n = maxOf(a?.size ?: 0, b?.size ?: 0)
                    val buf = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until n) {
                        val x1 = a?.getOrNull(i)?.toInt() ?: 0
                        val x2 = b?.getOrNull(i)?.toInt() ?: 0
                        buf.putShort((x1 + x2).coerceIn(-32768, 32767).toShort())
                    }
                    out.write(buf.array())
                    total += n * 2
                }
                out.seek(0)
                out.write(header(total))
            }
        }
    }

    fun stop() {
        running = false
        worker?.join()
    }

    // WAV: 16 бит, моно, 48000 Гц
    private fun header(len: Int): ByteArray =
        ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + len)
            put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(48000); putInt(96000)
            putShort(2); putShort(16)
            put("data".toByteArray()); putInt(len)
        }.array()
}
