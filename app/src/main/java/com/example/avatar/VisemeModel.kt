/*
 * The lip-sync model of "talking-avatar" (https://github.com/interviewflowai/talking-avatar), written again in Kotlin.
 * Copyright (c) 2026 InterviewFlowAI, MIT License. The licence ships with the app: assets/licenses/talking-avatar.txt
 */
package com.example.avatar

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import org.json.JSONObject

/** A small network that hears which shape a mouth makes: 16,000 samples a second go in, a shape for every 10 milliseconds comes out. */
class VisemeModel(file: ByteArray) {
    val rate: Int
    val window: Int
    val hop: Int
    val lookahead: Int
    private val points: Int
    private val bands: Int
    private val lowest: Float
    private val highest: Float
    private val logFloor: Float
    private val channels: Int
    private val kernel: Int
    private val dilations: IntArray
    private val classes: Int
    private val tensors: Map<String, FloatArray>
    private val filters: FloatArray

    init {
        val data = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        val length = data.int
        val head = JSONObject(String(file, 4, length))
        rate = head.getInt("SR")
        window = head.getInt("WIN")
        hop = head.getInt("HOP")
        points = head.getInt("NFFT")
        bands = head.getInt("N_MELS")
        lowest = head.getDouble("FMIN").toFloat()
        highest = head.getDouble("FMAX").toFloat()
        logFloor = head.getDouble("LOG_FLOOR").toFloat()
        channels = head.getInt("channels")
        kernel = head.getInt("kernel")
        dilations = head.getJSONArray("dilations").let { list -> IntArray(list.length()) { list.getInt(it) } }
        lookahead = head.getInt("lookahead")
        classes = head.getInt("classes")
        val list = head.getJSONArray("tensors")
        tensors = (0 until list.length()).associate { i ->
            val tensor = list.getJSONObject(i)
            val shape = tensor.getJSONArray("shape")
            val size = (0 until shape.length()).fold(1) { product, k -> product * shape.getInt(k) }
            data.position(4 + length + tensor.getInt("offset") * 4)
            tensor.getString("name") to FloatArray(size).also { data.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
        }
        filters = melFilters()
    }

    private fun melFilters(): FloatArray {
        fun toMel(f: Double) = 2595 * log10(1 + f / 700)
        fun toHz(m: Double) = 700 * (10.0.pow(m / 2595) - 1)
        val step = (toMel(highest.toDouble()) - toMel(lowest.toDouble())) / (bands + 1)
        val edges = DoubleArray(bands + 2) { toHz(toMel(lowest.toDouble()) + step * it) }
        val bins = points / 2 + 1
        return FloatArray(bands * bins) { i ->
            val hz = (i % bins).toDouble() * rate / points
            val (a, b, c) = Triple(edges[i / bins], edges[i / bins + 1], edges[i / bins + 2])
            max(0.0, min((hz - a) / (b - a), (c - hz) / (c - b))).toFloat()
        }
    }

    private fun tensor(name: String) = tensors.getValue(name)

    /** Listens to one voice. */
    inner class Stream {
        private val bell = FloatArray(window) { (0.5 - 0.5 * cos(2 * PI * it / window)).toFloat() }
        private val frame = FloatArray(window)
        private var at = 0
        private var filled = 0
        private var sinceHop = 0
        private val re = DoubleArray(points)
        private val im = DoubleArray(points)
        private val mel = FloatArray(bands)
        private val history = dilations.map { Array((kernel - 1) * it + 1) { FloatArray(channels) } }
        private val newest = IntArray(dilations.size)
        private var x = FloatArray(channels)
        private var y = FloatArray(channels)
        private val scores = FloatArray(classes)
        private val weights = dilations.indices.map { tensor("blocks.$it.weight") }
        private val biases = dilations.indices.map { tensor("blocks.$it.bias") }

        fun push(samples: FloatArray, onFrame: (Int) -> Unit) {
            for (sample in samples) {
                frame[at] = sample
                at = (at + 1) % window
                filled = min(window, filled + 1)
                sinceHop++
                if (filled == window && sinceHop >= hop) {
                    sinceHop = 0
                    onFrame(step())
                }
            }
        }

        private fun step(): Int {
            re.fill(0.0)
            im.fill(0.0)
            for (n in 0 until window) re[n] = (frame[(at + n) % window] * bell[n]).toDouble()
            fft(re, im)
            val bins = points / 2 + 1
            val mean = tensor("mean")
            val spread = tensor("std")
            for (m in 0 until bands) {
                var sum = 0.0
                for (k in 0 until bins) {
                    val share = filters[m * bins + k]
                    if (share > 0) sum += share * (re[k] * re[k] + im[k] * im[k])
                }
                mel[m] = ((ln(sum + logFloor) - mean[m]) / spread[m]).toFloat()
            }
            tensor("inp.bias").copyInto(x)
            add(x, tensor("inp.weight"), mel, 1, 0)
            dilations.forEachIndexed { l, d ->
                val past = history[l]
                newest[l] = (newest[l] + 1) % past.size
                x.copyInto(past[newest[l]])
                biases[l].copyInto(y)
                for (k in 0 until kernel) {
                    val back = (kernel - 1 - k) * d
                    add(y, weights[l], past[(newest[l] - back + past.size) % past.size], kernel, k)
                }
                for (c in 0 until channels) y[c] = x[c] + max(0f, y[c])
                x = y.also { y = x }
            }
            tensor("out.bias").copyInto(scores)
            add(scores, tensor("out.weight"), x, 1, 0)
            return scores.indices.maxBy { scores[it] }
        }

        /** y[o] += sum of w[o, i, tap] * x[i] */
        private fun add(y: FloatArray, w: FloatArray, x: FloatArray, taps: Int, tap: Int) {
            val ins = x.size
            for (o in y.indices) {
                var at = o * ins * taps + tap
                var sum = 0f
                for (value in x) {
                    sum += w[at] * value
                    at += taps
                }
                y[o] += sum
            }
        }
    }

    private companion object {
        fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit
                if (i < j) {
                    re[i] = re[j].also { re[j] = re[i] }
                    im[i] = im[j].also { im[j] = im[i] }
                }
            }
            var length = 2
            while (length <= n) {
                val half = length / 2
                for (k in 0 until half) {
                    val angle = -2 * PI * k / length
                    val wr = cos(angle)
                    val wi = sin(angle)
                    var i = k
                    while (i < n) {
                        val vr = re[i + half] * wr - im[i + half] * wi
                        val vi = re[i + half] * wi + im[i + half] * wr
                        re[i + half] = re[i] - vr
                        im[i + half] = im[i] - vi
                        re[i] += vr
                        im[i] += vi
                        i += length
                    }
                }
                length = length shl 1
            }
        }
    }
}

/** From now on the mouth makes this shape. [id] is the model's own number, [millis] counts from the start of the sound. */
data class MouthEvent(val id: Int, val millis: Double)

/** Hears the changes of the mouth in a sound of any rate. */
class VisemeDetector(private val model: VisemeModel, private val inRate: Int, private val onEvent: (MouthEvent) -> Unit) {
    private val resampler = Resampler(inRate, model.rate)
    private val stream = model.Stream()
    private var frames = 0
    private var last = -1
    private var candidate = -1
    private var run = 0

    fun push(samples: FloatArray) = stream.push(resampler.push(samples), ::onFrame)

    /** The model answers a little late. This gets the last sounds out of it. */
    fun flush() = push(FloatArray(ceil(((model.lookahead + SHORTEST) * model.hop + model.window).toDouble() * inRate / model.rate).toInt() + 64))

    private fun onFrame(id: Int) {
        frames++
        if (frames <= model.lookahead) return // These speak of the time before the sound began.
        run = if (id == candidate) run + 1 else 1
        candidate = id
        if (id == last) return
        // One odd frame must not make the mouth twitch. But a p, b or m after silence is often heard for one frame only.
        if (run < SHORTEST && !(id == LIPS_SHUT && last == SILENCE)) return
        last = id
        val first = frames - run
        onEvent(MouthEvent(id, ((first - model.lookahead) * model.hop + model.window / 2.0) / model.rate * 1000))
    }

    companion object {
        private const val SHORTEST = 2
        const val SILENCE = 0
        private const val LIPS_SHUT = 21
    }
}

/** Changes the rate of a sound, piece by piece, without moving anything in time. */
class Resampler(inRate: Int, outRate: Int) {
    private val step = inRate.toDouble() / outRate
    private val cutoff = 0.9 * min(inRate, outRate) / 2 / inRate
    private val half = ceil(CROSSINGS / (2 * cutoff)).toInt()
    private val kernels = Array(PHASES) { p ->
        val part = p.toDouble() / PHASES
        FloatArray(2 * half) { i ->
            val d = i - half + 1 - part
            val x = 2 * cutoff * d
            val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
            val w = 0.42 + 0.5 * cos(PI * d / half) + 0.08 * cos(2 * PI * d / half)
            (2 * cutoff * sinc * w).toFloat()
        }
    }
    private var input = FloatArray(half - 1)
    private var position = (half - 1).toDouble()

    fun push(samples: FloatArray): FloatArray {
        val all = input + samples
        var out = FloatArray((samples.size / step).toInt() + 2)
        var count = 0
        while (true) {
            var base = floor(position).toInt()
            var phase = ((position - base) * PHASES).roundToInt()
            if (phase == PHASES) {
                base++
                phase = 0
            }
            if (base + half >= all.size) break
            val kernel = kernels[phase]
            var sum = 0f
            val start = base - half + 1
            for (i in kernel.indices) sum += kernel[i] * all[start + i]
            if (count == out.size) out = out.copyOf(count * 2)
            out[count++] = sum
            position += step
        }
        val keep = max(0, floor(position).toInt() - half + 1)
        input = all.copyOfRange(min(keep, all.size), all.size)
        position -= keep
        return out.copyOf(count)
    }

    private companion object {
        const val CROSSINGS = 12
        const val PHASES = 128
    }
}
