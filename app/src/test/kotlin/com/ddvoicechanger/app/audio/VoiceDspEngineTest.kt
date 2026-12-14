package com.ddvoicechanger.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VoiceDspEngineTest {
    @Test
    fun allVoiceModesProduceFiniteNonClippingAudio() {
        val sr = 48000
        val engine = VoiceDspEngine(sr)
        val input = FloatArray(480)
        val output = FloatArray(480)
        val bars = FloatArray(16)

        for (mode in VoiceMode.entries) {
            engine.selectModeForTest(mode)
            var maxPeak = 0f
            val totalBlocks = 100 // 1.0 second of speech-range harmonic signal
            for (b in 0 until totalBlocks) {
                for (i in 0 until 480) {
                    val t = (b * 480 + i).toDouble() / sr
                    input[i] = (
                        0.45 * sin(2.0 * PI * 135.0 * t) +
                            0.22 * sin(2.0 * PI * 270.0 * t) +
                            0.12 * sin(2.0 * PI * 405.0 * t)
                        ).toFloat()
                }
                engine.process(input, output, 480)
                for (i in 0 until 480) {
                    val s = output[i]
                    assertTrue("${mode.id}: non-finite sample", s.isFinite())
                    val a = abs(s)
                    if (a > maxPeak) maxPeak = a
                }
            }
            assertTrue("${mode.id}: peak too high ($maxPeak)", maxPeak <= 0.96f)
            assertTrue("${mode.id}: unexpected silence", maxPeak > 0.05f)
            VoiceDspEngine.computeSpectrumBars(output, 480, bars, sr)
            assertTrue("${mode.id}: spectrum bars finite", bars.all { it.isFinite() && it in 0f..1f })
        }
    }

    @Test
    fun resetParametersRestoreDefaults() {
        val engine = VoiceDspEngine(48000)
        engine.updateParams(TuningParams(VoiceMode.DEEP_BASS, pitchSemitones = 5.0f, formantSemitones = 3.0f, gateThresholdDb = -30f))
        assertEquals(5.0f, engine.params.pitchSemitones, 1e-4f)
        engine.updateParams(
            TuningParams(
                mode = VoiceMode.DEEP_BASS,
                pitchSemitones = VoiceMode.DEEP_BASS.defaultPitchSt,
                formantSemitones = VoiceMode.DEEP_BASS.defaultFormantSt,
                gateThresholdDb = VoiceMode.DEEP_BASS.defaultGateDb,
            )
        )
        assertEquals(-3.4f, engine.params.pitchSemitones, 1e-4f)
        assertEquals(-2.5f, engine.params.formantSemitones, 1e-4f)
    }

    private fun VoiceDspEngine.selectModeForTest(mode: VoiceMode) {
        updateParams(
            TuningParams(
                mode = mode,
                pitchSemitones = mode.defaultPitchSt,
                formantSemitones = mode.defaultFormantSt,
                gateThresholdDb = mode.defaultGateDb,
            )
        )
    }
}
