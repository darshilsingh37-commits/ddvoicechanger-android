package com.ddvoicechanger.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

enum class OutputRouteMode(val label: String) {
    MONITOR_HEADSET("Headset / USB-C Loopback"),
    SPEAKERPHONE("Speakerphone (External Call)"),
    QUIET_RECORD("Silent / Voice Note Only"),
}

data class VoiceUiState(
    val mode: VoiceMode = VoiceMode.INDIAN_FEMALE,
    val pitchSt: Float = VoiceMode.INDIAN_FEMALE.defaultPitchSt,
    val formantSt: Float = VoiceMode.INDIAN_FEMALE.defaultFormantSt,
    val gateDb: Float = VoiceMode.INDIAN_FEMALE.defaultGateDb,
    val isLiveActive: Boolean = false,
    val isRecordingNote: Boolean = false,
    val isPlayingNote: Boolean = false,
    val hasRecordedNote: Boolean = false,
    val recordedDurationSec: Float = 0f,
    val monitorEnabled: Boolean = true,
    val routeMode: OutputRouteMode = OutputRouteMode.MONITOR_HEADSET,
    val autoCallPromptEnabled: Boolean = true,
    val keepAliveInBackground: Boolean = true,
    val activeCallDetected: Boolean = false,
    val callPromptPending: Boolean = false,
    val hasHeadsetOrUsbConnected: Boolean = false,
    val micInDb: Float = -60f,
    val voiceOutDb: Float = -60f,
    val procMs: Float = 0f,
    val sampleRate: Int = 48000,
    val spectrumBars: List<Float> = List(16) { 0f },
    val statusText: String = "Standby · Clean Mic",
    val errorText: String? = null,
)

/**
 * Thread-safe singleton controller coordinating the real-time Kotlin DSP engine,
 * Android AudioRecord/AudioTrack loop, call-state restoration, and WAV voice-note recorder.
 */
object VoiceEngineController {
    private const val SAMPLE_RATE = 48000
    private const val FRAME_SAMPLES = 480 // 10 ms at 48 kHz

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private val dsp = VoiceDspEngine(SAMPLE_RATE)
    private var recorder: WavVoiceRecorder? = null

    private val running = AtomicBoolean(false)
    private var audioThread: Thread? = null
    private var appContext: Context? = null

    private var recordSession: AudioRecord? = null
    private var trackSession: AudioTrack? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            recorder = WavVoiceRecorder(context.applicationContext, SAMPLE_RATE)
        }
        refreshAudioDevices()
    }

    fun refreshAudioDevices() {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasExternal = outs.any { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                else -> false
            }
        }
        _state.update { it.copy(hasHeadsetOrUsbConnected = hasExternal) }
    }

    fun selectMode(mode: VoiceMode) {
        val next = TuningParams(
            mode = mode,
            pitchSemitones = mode.defaultPitchSt,
            formantSemitones = mode.defaultFormantSt,
            gateThresholdDb = mode.defaultGateDb,
        )
        dsp.updateParams(next)
        _state.update {
            it.copy(
                mode = mode,
                pitchSt = mode.defaultPitchSt,
                formantSt = mode.defaultFormantSt,
                gateDb = mode.defaultGateDb,
                errorText = null,
            )
        }
    }

    fun updateTuning(pitchSt: Float? = null, formantSt: Float? = null, gateDb: Float? = null) {
        val cur = _state.value
        val nextPitch = pitchSt ?: cur.pitchSt
        val nextFormant = formantSt ?: cur.formantSt
        val nextGate = gateDb ?: cur.gateDb
        dsp.updateParams(
            TuningParams(
                mode = cur.mode,
                pitchSemitones = nextPitch,
                formantSemitones = nextFormant,
                gateThresholdDb = nextGate,
            )
        )
        _state.update { it.copy(pitchSt = nextPitch, formantSt = nextFormant, gateDb = nextGate) }
    }

    fun setMonitorEnabled(enabled: Boolean) {
        _state.update { it.copy(monitorEnabled = enabled) }
    }

    fun setRouteMode(route: OutputRouteMode) {
        _state.update { it.copy(routeMode = route) }
        val ctx = appContext
        if (running.get() && ctx != null) {
            applyOutputRoute(ctx, route)
        }
    }

    fun setAutoCallPrompt(enabled: Boolean) {
        _state.update { it.copy(autoCallPromptEnabled = enabled) }
    }

    fun setKeepAliveInBackground(enabled: Boolean) {
        _state.update { it.copy(keepAliveInBackground = enabled) }
    }

    fun resetDefaults() {
        val activeMode = _state.value.mode
        val next = TuningParams(
            mode = activeMode,
            pitchSemitones = activeMode.defaultPitchSt,
            formantSemitones = activeMode.defaultFormantSt,
            gateThresholdDb = activeMode.defaultGateDb,
        )
        dsp.updateParams(next)
        _state.update {
            it.copy(
                pitchSt = activeMode.defaultPitchSt,
                formantSt = activeMode.defaultFormantSt,
                gateDb = activeMode.defaultGateDb,
                monitorEnabled = true,
                autoCallPromptEnabled = true,
                keepAliveInBackground = true,
                errorText = null,
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startLiveEngine(context: Context, forVoiceNoteOnly: Boolean = false) {
        init(context)
        if (running.get()) return
        refreshAudioDevices()

        _state.update {
            it.copy(
                errorText = null,
                statusText = if (it.activeCallDetected) "Live · Call Mode" else "Live · Transforming Voice",
                callPromptPending = false,
            )
        }
        dsp.reset()
        running.set(true)

        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            runAudioLoop(context.applicationContext, forVoiceNoteOnly)
        }, "ddvc-dsp-audio")
        audioThread = thread
        thread.start()
        _state.update { it.copy(isLiveActive = true) }
    }

    fun stopLiveEngine() {
        running.set(false)
        if (_state.value.isRecordingNote) {
            stopVoiceNoteRecordingInternal()
        }
        audioThread?.join(600)
        audioThread = null
        releaseAudioHardware()
        _state.update {
            it.copy(
                isLiveActive = false,
                isRecordingNote = false,
                micInDb = -60f,
                voiceOutDb = -60f,
                procMs = 0f,
                spectrumBars = List(16) { 0f },
                statusText = "Standby · Clean Mic",
            )
        }
    }

    fun startVoiceNoteRecording(context: Context) {
        init(context)
        recorder?.startRecording()
        if (!running.get()) {
            // If user taps Record while standby, run engine quietly so speaker doesn't feed back into mic
            _state.update { it.copy(isRecordingNote = true, hasRecordedNote = false) }
            startLiveEngine(context, forVoiceNoteOnly = true)
        } else {
            _state.update { it.copy(isRecordingNote = true, hasRecordedNote = false) }
        }
    }

    fun stopVoiceNoteRecording(stopEngineIfSilent: Boolean = true) {
        stopVoiceNoteRecordingInternal()
        if (stopEngineIfSilent && _state.value.routeMode == OutputRouteMode.QUIET_RECORD) {
            stopLiveEngine()
        }
    }

    private fun stopVoiceNoteRecordingInternal() {
        val dur = recorder?.stopRecording() ?: 0f
        _state.update {
            it.copy(
                isRecordingNote = false,
                hasRecordedNote = dur > 0.15f,
                recordedDurationSec = dur,
            )
        }
    }

    fun togglePreviewPlayback() {
        val rec = recorder ?: return
        if (_state.value.isPlayingNote) {
            rec.stopPlayback()
            _state.update { it.copy(isPlayingNote = false) }
        } else {
            if (running.get()) stopLiveEngine()
            _state.update { it.copy(isPlayingNote = true) }
            rec.playPreview {
                _state.update { it.copy(isPlayingNote = false) }
            }
        }
    }

    fun buildShareVoiceNoteIntent(context: Context): Intent? {
        return recorder?.buildShareIntent(context)
    }

    fun deleteRecordedNote() {
        recorder?.deleteNote()
        _state.update { it.copy(hasRecordedNote = false, recordedDurationSec = 0f, isPlayingNote = false) }
    }

    fun onCallStarted(context: Context) {
        init(context)
        if (!_state.value.autoCallPromptEnabled) return
        _state.update {
            it.copy(
                activeCallDetected = true,
                callPromptPending = !running.get(),
            )
        }
        VoiceForegroundService.showCallPromptNotification(context)
    }

    fun onCallEnded(context: Context) {
        _state.update {
            it.copy(
                activeCallDetected = false,
                callPromptPending = false,
            )
        }
        VoiceForegroundService.dismissCallPromptNotification(context)
        if (running.get()) {
            VoiceForegroundService.stopServiceAndEngine(context)
        } else {
            restoreNormalAudioMode(context)
        }
    }

    fun dismissCallPrompt(context: Context) {
        _state.update { it.copy(callPromptPending = false) }
        VoiceForegroundService.dismissCallPromptNotification(context)
    }

    @SuppressLint("MissingPermission")
    private fun runAudioLoop(ctx: Context, forVoiceNoteOnly: Boolean) {
        var rec: AudioRecord? = null
        var trk: AudioTrack? = null
        try {
            val minRecBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_FLOAT,
            ).coerceAtLeast(FRAME_SAMPLES * 4 * 4)

            val source = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            } else {
                MediaRecorder.AudioSource.MIC
            }

            rec = AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minRecBytes * 2)
                .build()

            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("Microphone initialization failed. Check permission.")
            }
            recordSession = rec

            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
            }

            val minTrkBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT,
            ).coerceAtLeast(FRAME_SAMPLES * 4 * 4)

            val trackBuilder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minTrkBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            trk = trackBuilder.build()
            trackSession = trk

            applyOutputRoute(ctx, _state.value.routeMode)

            val inBuf = FloatArray(FRAME_SAMPLES)
            val outBuf = FloatArray(FRAME_SAMPLES)
            val bars = FloatArray(16)
            var frameCounter = 0

            rec.startRecording()
            trk.play()

            while (running.get()) {
                val readCount = rec.read(inBuf, 0, FRAME_SAMPLES, AudioRecord.READ_BLOCKING)
                if (readCount <= 0) continue

                val t0 = System.nanoTime()
                dsp.process(inBuf, outBuf, readCount)
                val dtMs = (System.nanoTime() - t0) / 1_000_000f

                val st = _state.value
                if (st.isRecordingNote) {
                    recorder?.writeSamples(outBuf, readCount)
                }

                val shouldOutput = !forVoiceNoteOnly &&
                    st.monitorEnabled &&
                    st.routeMode != OutputRouteMode.QUIET_RECORD &&
                    (st.routeMode == OutputRouteMode.SPEAKERPHONE || st.hasHeadsetOrUsbConnected)

                if (shouldOutput) {
                    trk.write(outBuf, 0, readCount, AudioTrack.WRITE_BLOCKING)
                }

                frameCounter++
                if (frameCounter % 4 == 0) {
                    val inDb = VoiceDspEngine.computeRmsDb(inBuf, readCount)
                    val outDb = VoiceDspEngine.computeRmsDb(outBuf, readCount)
                    VoiceDspEngine.computeSpectrumBars(outBuf, readCount, bars, SAMPLE_RATE)
                    val barList = bars.toList()
                    _state.update {
                        it.copy(
                            micInDb = inDb,
                            voiceOutDb = outDb,
                            procMs = dtMs,
                            spectrumBars = barList,
                        )
                    }
                }
            }
        } catch (exc: Exception) {
            running.set(false)
            _state.update {
                it.copy(
                    isLiveActive = false,
                    errorText = exc.message ?: "Audio stream failed",
                    statusText = "Error · Clean Mic",
                )
            }
        } finally {
            releaseAudioHardware()
            restoreNormalAudioMode(ctx)
        }
    }

    private fun applyOutputRoute(ctx: Context, route: OutputRouteMode) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (route) {
            OutputRouteMode.SPEAKERPHONE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val spk = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (spk != null) am.setCommunicationDevice(spk)
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = true
                }
            }
            OutputRouteMode.MONITOR_HEADSET, OutputRouteMode.QUIET_RECORD -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = false
                }
            }
        }
    }

    private fun restoreNormalAudioMode(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
    }

    private fun releaseAudioHardware() {
        try { aec?.release() } catch (_: Exception) {}
        try { ns?.release() } catch (_: Exception) {}
        aec = null
        ns = null
        try { recordSession?.stop() } catch (_: Exception) {}
        try { recordSession?.release() } catch (_: Exception) {}
        recordSession = null
        try { trackSession?.pause(); trackSession?.flush() } catch (_: Exception) {}
        try { trackSession?.stop() } catch (_: Exception) {}
        try { trackSession?.release() } catch (_: Exception) {}
        trackSession = null
    }
}
