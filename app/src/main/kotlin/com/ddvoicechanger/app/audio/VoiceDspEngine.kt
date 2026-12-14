package com.ddvoicechanger.app.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class VoiceMode(
    val id: String,
    val title: String,
    val badge: String,
    val description: String,
    val defaultPitchSt: Float,
    val defaultFormantSt: Float,
    val defaultGateDb: Float,
) {
    INDIAN_FEMALE(
        id = "indian_female",
        title = "Indian Female",
        badge = "Crystal HD",
        description = "Bright feminine pitch & formant clarity with zero clipping",
        defaultPitchSt = 6.2f,
        defaultFormantSt = 2.2f,
        defaultGateDb = -62f,
    ),
    DEEP_BASS(
        id = "deep_bass",
        title = "Deep Bass Male",
        badge = "DSP · <15ms",
        description = "Zero-garble WSOLA baritone depth + warm studio chest punch",
        defaultPitchSt = -3.4f,
        defaultFormantSt = -2.5f,
        defaultGateDb = -52f,
    ),
    BROADCAST(
        id = "broadcast",
        title = "Broadcast Studio",
        badge = "DSP · <10ms",
        description = "Crisp podcast clarity, proximity warmth & gentle dynamics",
        defaultPitchSt = -0.9f,
        defaultFormantSt = -0.5f,
        defaultGateDb = -52f,
    ),
    BYPASS(
        id = "bypass",
        title = "Clean Mic",
        badge = "Bypass",
        description = "Natural transparent mic passthrough with soft noise gate",
        defaultPitchSt = 0.0f,
        defaultFormantSt = 0.0f,
        defaultGateDb = -58f,
    ),
}

data class TuningParams(
    val mode: VoiceMode = VoiceMode.INDIAN_FEMALE,
    val pitchSemitones: Float = VoiceMode.INDIAN_FEMALE.defaultPitchSt,
    val formantSemitones: Float = VoiceMode.INDIAN_FEMALE.defaultFormantSt,
    val gateThresholdDb: Float = VoiceMode.INDIAN_FEMALE.defaultGateDb,
)

private class BiquadFilter {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var z1 = 0.0
    private var z2 = 0.0

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    fun setHighPass(freq: Double, sr: Int, q: Double = 0.70710678) {
        val w0 = 2.0 * PI * freq / sr
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosW0) * 0.5) / a0
        b1 = (-(1.0 + cosW0)) / a0
        b2 = ((1.0 + cosW0) * 0.5) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha) / a0
    }

    fun setPeaking(freq: Double, gainDb: Double, q: Double, sr: Int) {
        if (abs(gainDb) < 0.05) {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq / sr
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosW0) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosW0) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    fun setShelf(freq: Double, gainDb: Double, slope: Double, sr: Int, high: Boolean) {
        if (abs(gainDb) < 0.05) {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 * 0.5 * sqrt(max(0.01, (a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        if (high) {
            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
            b2 = (a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
            a2 = ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
        } else {
            val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
            b2 = (a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
            a2 = ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
        }
    }

    fun processInPlace(samples: FloatArray, count: Int) {
        for (i in 0 until count) {
            val x = samples[i].toDouble()
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            samples[i] = y.toFloat()
        }
    }
}

/**
 * Real-time normalized WSOLA + Formant Tilt + Studio Dynamics DSP engine (48 kHz mono).
 * Zero allocations during steady-state block processing to guarantee glitch-free audio on Android.
 */
class VoiceDspEngine(private val sampleRate: Int = 48000) {
    private val winLen = (sampleRate * 0.020f).toInt()      // 960 samples (20 ms)
    private val overlap = winLen / 2                         // 480 samples (10 ms)
    private val searchRad = (sampleRate * 0.007f).toInt()    // 336 samples (7 ms)

    private val fadeIn = FloatArray(overlap) { i ->
        val s = sin((PI * 0.5) * i / (overlap - 1).coerceAtLeast(1))
        (s * s).toFloat()
    }
    private val fadeOut = FloatArray(overlap) { i -> 1f - fadeIn[i] }

    private val inFifoCap = winLen + searchRad * 2 + 8192
    private val inFifo = FloatArray(inFifoCap)
    private var inFifoLen = winLen + searchRad * 2
    private var readPos = searchRad.toDouble()

    private val wsolaTail = FloatArray(overlap)
    private val stretchedCap = winLen + 8192
    private val stretchedFifo = FloatArray(stretchedCap)
    private var stretchedLen = winLen
    private var posFrac = 0.0

    private val hpFilter = BiquadFilter().apply { setHighPass(82.0, sampleRate) }
    private val eqLowShelf = BiquadFilter()
    private val eqMid = BiquadFilter()
    private val eqPresence = BiquadFilter()
    private val eqDeHarsh = BiquadFilter()
    private val eqAirShelf = BiquadFilter()

    private var gateGain = 1f
    private var compEnv = 0f
    private var compGain = 1f

    @Volatile
    var params: TuningParams = TuningParams()
        private set

    init {
        configureEq(params)
        reset()
    }

    @Synchronized
    fun updateParams(newParams: TuningParams) {
        val prevMode = params.mode
        params = newParams
        configureEq(newParams)
        if (prevMode != newParams.mode) {
            resetBuffersOnly()
        }
    }

    @Synchronized
    fun reset() {
        resetBuffersOnly()
        hpFilter.reset()
        eqLowShelf.reset()
        eqMid.reset()
        eqPresence.reset()
        eqDeHarsh.reset()
        eqAirShelf.reset()
        gateGain = 1f
        compEnv = 0f
        compGain = 1f
    }

    private fun resetBuffersOnly() {
        inFifo.fill(0f)
        inFifoLen = winLen + searchRad * 2
        readPos = searchRad.toDouble()
        wsolaTail.fill(0f)
        stretchedFifo.fill(0f)
        stretchedLen = winLen
        posFrac = 0.0
    }

    private fun configureEq(p: TuningParams) {
        when (p.mode) {
            VoiceMode.INDIAN_FEMALE -> {
                val fBoost = (p.formantSemitones * 1.15).coerceIn(-4.0, 5.5)
                eqLowShelf.setShelf(180.0, (-3.2 - fBoost * 0.45).coerceIn(-6.5, 2.0), 0.8, sampleRate, high = false)
                eqMid.setPeaking(340.0, -2.0, 1.0, sampleRate)
                eqPresence.setPeaking(2650.0, (2.2 + fBoost * 0.45).coerceIn(-2.0, 5.0), 1.0, sampleRate)
                eqDeHarsh.setPeaking(5400.0, -2.2, 1.3, sampleRate)
                eqAirShelf.setShelf(9000.0, 1.4, 0.75, sampleRate, high = true)
            }
            VoiceMode.DEEP_BASS -> {
                val throat = ((p.pitchSemitones - p.formantSemitones) * 1.2).coerceIn(-4.0, 4.5)
                eqLowShelf.setShelf(115.0, 3.2 + max(0.0, throat * 0.5), 0.75, sampleRate, high = false)
                eqMid.setPeaking(380.0, -2.0, 1.2, sampleRate)
                eqPresence.setPeaking(3400.0, 2.2 - max(0.0, throat * 0.25), 1.1, sampleRate)
                eqDeHarsh.setPeaking(5600.0, -0.8, 1.2, sampleRate)
                eqAirShelf.setShelf(9500.0, 1.2, 0.75, sampleRate, high = true)
            }
            VoiceMode.BROADCAST -> {
                val tilt = ((p.pitchSemitones - p.formantSemitones) * 0.8).coerceIn(-3.0, 3.0)
                eqLowShelf.setShelf(115.0, 3.0 + tilt * 0.3, 0.75, sampleRate, high = false)
                eqMid.setPeaking(380.0, -2.2, 1.2, sampleRate)
                eqPresence.setPeaking(3400.0, 3.2, 1.1, sampleRate)
                eqDeHarsh.setPeaking(5600.0, -0.5, 1.2, sampleRate)
                eqAirShelf.setShelf(9500.0, 2.0, 0.75, sampleRate, high = true)
            }
            VoiceMode.BYPASS -> {
                val tilt = p.formantSemitones.toDouble()
                eqLowShelf.setShelf(140.0, (-tilt * 0.6).coerceIn(-4.0, 4.0), 0.75, sampleRate, high = false)
                eqMid.setPeaking(400.0, 0.0, 1.0, sampleRate)
                eqPresence.setPeaking(3000.0, (tilt * 0.5).coerceIn(-4.0, 4.0), 1.0, sampleRate)
                eqDeHarsh.setPeaking(5500.0, 0.0, 1.0, sampleRate)
                eqAirShelf.setShelf(9000.0, 0.0, 0.75, sampleRate, high = true)
            }
        }
    }

    @Synchronized
    fun process(input: FloatArray, output: FloatArray, count: Int = input.size) {
        if (count <= 0) return
        val p = params
        System.arraycopy(input, 0, output, 0, count)

        hpFilter.processInPlace(output, count)
        applyGateInPlace(output, count, p.gateThresholdDb)

        val pitchRatio = 2.0.pow(p.pitchSemitones / 12.0)
        if (abs(p.pitchSemitones) > 0.05f) {
            wsolaPitchShift(output, count, pitchRatio)
        }

        eqLowShelf.processInPlace(output, count)
        eqMid.processInPlace(output, count)
        eqPresence.processInPlace(output, count)
        eqDeHarsh.processInPlace(output, count)
        eqAirShelf.processInPlace(output, count)

        applyCompressorLimiter(output, count, p.mode)
    }

    private fun applyGateInPlace(buf: FloatArray, count: Int, thresholdDb: Float) {
        var sumSq = 1e-12
        for (i in 0 until count) {
            val v = buf[i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / count)
        val db = 20.0 * log10(rms + 1e-9)
        val target = if (db >= thresholdDb) 1.0 else max(0.05, 10.0.pow((db - thresholdDb) / 20.0))
        val alpha = if (target > gateGain) 0.40 else 0.08
        val newGain = ((1.0 - alpha) * gateGain + alpha * target).toFloat()
        for (i in 0 until count) {
            val g = gateGain + (newGain - gateGain) * (i.toFloat() / count)
            buf[i] *= g
        }
        gateGain = newGain
    }

    private fun wsolaPitchShift(buf: FloatArray, count: Int, pitchRatio: Double) {
        if (inFifoLen + count > inFifoCap) {
            resetBuffersOnly()
        }
        System.arraycopy(buf, 0, inFifo, inFifoLen, count)
        inFifoLen += count

        val analysisHop = overlap / pitchRatio
        val needEnd = winLen + searchRad

        var tailPeak = 0f
        for (i in 0 until overlap) {
            val a = abs(wsolaTail[i])
            if (a > tailPeak) tailPeak = a
        }

        while (readPos + needEnd <= inFifoLen) {
            val nom = kotlin.math.round(readPos).toInt()
            val lo = max(0, nom - searchRad)
            val hi = min(inFifoLen - winLen, nom + searchRad)

            var bestPos = nom
            if (hi > lo && tailPeak > 1e-4f) {
                var bestScore = Float.NEGATIVE_INFINITY
                for (cand in lo..hi) {
                    var dot = 0f
                    var en = 1e-8f
                    for (k in 0 until overlap) {
                        val s = inFifo[cand + k]
                        dot += s * wsolaTail[k]
                        en += s * s
                    }
                    val ncc = dot / (sqrt(en) + 1e-6f)
                    if (ncc > bestScore) {
                        bestScore = ncc
                        bestPos = cand
                    }
                }
            }

            if (stretchedLen + overlap > stretchedCap) {
                val trim = stretchedLen - overlap
                if (trim > 0) {
                    System.arraycopy(stretchedFifo, trim, stretchedFifo, 0, overlap)
                    stretchedLen = overlap
                }
            }
            for (k in 0 until overlap) {
                stretchedFifo[stretchedLen + k] = inFifo[bestPos + k] * fadeIn[k] + wsolaTail[k] * fadeOut[k]
            }
            stretchedLen += overlap

            System.arraycopy(inFifo, bestPos + overlap, wsolaTail, 0, overlap)
            tailPeak = 0f
            for (k in 0 until overlap) {
                val a = abs(wsolaTail[k])
                if (a > tailPeak) tailPeak = a
            }
            readPos += analysisHop
        }

        val drop = max(0, readPos.toInt() - searchRad)
        if (drop > 0 && drop <= inFifoLen) {
            val rem = inFifoLen - drop
            System.arraycopy(inFifo, drop, inFifo, 0, rem)
            inFifoLen = rem
            readPos -= drop
        }

        val needStretched = ceil(posFrac + count * pitchRatio).toInt() + 2
        if (stretchedLen >= needStretched) {
            for (i in 0 until count) {
                val idx = posFrac + i * pitchRatio
                val i0 = floor(idx).toInt()
                val frac = (idx - i0).toFloat()
                buf[i] = stretchedFifo[i0] * (1f - frac) + stretchedFifo[i0 + 1] * frac
            }
            val endPos = posFrac + count * pitchRatio
            val consumed = floor(endPos).toInt()
            posFrac = endPos - consumed
            val rem = stretchedLen - consumed
            System.arraycopy(stretchedFifo, consumed, stretchedFifo, 0, rem)
            stretchedLen = rem
        } else {
            buf.fill(0f, 0, count)
        }
    }

    private fun applyCompressorLimiter(buf: FloatArray, count: Int, mode: VoiceMode) {
        val thresholdDb: Double
        val ratio: Double
        val makeupDb: Double
        when (mode) {
            VoiceMode.DEEP_BASS -> {
                thresholdDb = -18.0; ratio = 2.4; makeupDb = 2.5
            }
            VoiceMode.BROADCAST -> {
                thresholdDb = -18.0; ratio = 2.6; makeupDb = 3.0
            }
            VoiceMode.INDIAN_FEMALE -> {
                thresholdDb = -16.0; ratio = 2.2; makeupDb = 2.2
            }
            VoiceMode.BYPASS -> {
                for (i in 0 until count) {
                    buf[i] = (0.95 * tanh(buf[i].toDouble() / 0.95)).toFloat()
                }
                return
            }
        }

        var peak = 0f
        for (i in 0 until count) {
            val a = abs(buf[i])
            if (a > peak) peak = a
        }
        val alpha = if (peak > compEnv) 0.25f else 0.04f
        compEnv = (1f - alpha) * compEnv + alpha * peak
        val envDb = 20.0 * log10(compEnv.toDouble() + 1e-9)

        var gainDb = makeupDb
        if (envDb > thresholdDb) {
            gainDb -= (envDb - thresholdDb) * (1.0 - 1.0 / ratio)
        }
        val targetGain = 10.0.pow(gainDb / 20.0).toFloat()
        val prevGain = compGain
        for (i in 0 until count) {
            val g = prevGain + (targetGain - prevGain) * (i.toFloat() / count)
            val s = (buf[i] * g).toDouble()
            buf[i] = (0.95 * tanh(s / 0.95)).toFloat()
        }
        compGain = targetGain
    }

    companion object {
        fun computeRmsDb(buf: FloatArray, count: Int): Float {
            if (count <= 0) return -60f
            var sumSq = 1e-12
            for (i in 0 until count) {
                val v = buf[i].toDouble()
                sumSq += v * v
            }
            val db = 20.0 * log10(sqrt(sumSq / count) + 1e-9)
            return db.coerceIn(-60.0, 0.0).toFloat()
        }

        /** Lightweight 16-band Goertzel / bin-free energy visualizer (150 Hz .. 5200 Hz). */
        fun computeSpectrumBars(buf: FloatArray, count: Int, outBars: FloatArray, sampleRate: Int = 48000) {
            val n = min(count, 256)
            if (n < 64) {
                outBars.fill(0f)
                return
            }
            val bandCount = outBars.size
            for (b in 0 until bandCount) {
                val freq = 140.0 * 1.24.pow(b.toDouble())
                val w = 2.0 * PI * freq / sampleRate
                val coeff = 2.0 * cos(w)
                var s0 = 0.0
                var s1 = 0.0
                var s2 = 0.0
                for (i in 0 until n) {
                    val win = 0.5 * (1.0 - cos(2.0 * PI * i / (n - 1)))
                    s0 = buf[i] * win + coeff * s1 - s2
                    s2 = s1
                    s1 = s0
                }
                val power = sqrt(max(0.0, s1 * s1 + s2 * s2 - coeff * s1 * s2)) / n
                val norm = (ln(1.0 + power * 45.0) * 0.42).coerceIn(0.0, 1.0)
                outBars[b] = norm.toFloat()
            }
        }
    }
}
