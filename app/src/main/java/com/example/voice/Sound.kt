package com.example.voice

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A piece of sound with one channel. [rate] is how many [samples] there are for each second. */
class Sound(val samples: ShortArray, val rate: Int) {
    /** In milliseconds. */
    val length get() = samples.size * 1000L / rate

    fun floats() = FloatArray(samples.size) { samples[it] / 32768f }

    companion object {
        /** From raw samples in 16 bits, as the servers send them. */
        fun ofPcm(bytes: ByteArray, rate: Int): Sound {
            val samples = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            return Sound(samples, rate)
        }

        /** Null if it is no uncompressed WAV file in 16 bits. Several channels become one. */
        fun ofWav(file: InputStream): Sound? = ofWav(file.readBytes())

        fun ofWav(bytes: ByteArray): Sound? {
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            fun word(at: Int) = String(bytes, at, 4, Charsets.US_ASCII)
            if (bytes.size < 44 || word(0) != "RIFF" || word(8) != "WAVE") return null
            var at = 12
            var channels = 0
            var rate = 0
            while (at + 8 <= bytes.size) {
                // A file that was cut off says that it is longer than it is. So does one that is still being written.
                val said = data.getInt(at + 4)
                val size = if (said < 0) bytes.size - at - 8 else said.coerceAtMost(bytes.size - at - 8)
                when (word(at)) {
                    "fmt " -> {
                        channels = data.getShort(at + 10).toInt()
                        rate = data.getInt(at + 12)
                        if (data.getShort(at + 22).toInt() != 16 || channels < 1) return null
                    }
                    "data" -> {
                        if (rate == 0) return null
                        val all = ShortArray(size / 2)
                        data.position(at + 8)
                        data.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all)
                        if (channels == 1) return Sound(all, rate)
                        return Sound(ShortArray(all.size / channels) { i -> (0 until channels).sumOf { all[i * channels + it].toInt() }.div(channels).toShort() }, rate)
                    }
                }
                at += 8 + size + size % 2
            }
            return null
        }

        /** The first 44 bytes of a WAV file with one channel in 16 bits. [size] is how many bytes of sound follow. */
        fun wavHeader(size: Int, rate: Int): ByteArray =
            ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
            }.array()
    }

    fun toWav(): ByteArray {
        val body = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        body.asShortBuffer().put(samples)
        return wavHeader(samples.size * 2, rate) + body.array()
    }
}
