package com.ddvoicechanger.app.audio

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.core.content.FileProvider
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.roundToInt

/**
 * Lightweight PCM16 WAV voice-note writer + preview player stored in app cache
 * so previous voice notes overwrite cleanly and never bloat phone storage.
 */
class WavVoiceRecorder(context: Context, private val sampleRate: Int = 48000) {
    private val notesDir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
    val outputFile = File(notesDir, "ddvoicechanger_note.wav")

    private var stream: BufferedOutputStream? = null
    private var pcmShortBuf = ByteArray(0)
    private var dataBytesWritten: Long = 0L
    @Volatile
    private var playThread: Thread? = null
    @Volatile
    private var playing = false

    @Synchronized
    fun startRecording() {
        stopPlayback()
        closeQuietly()
        // Keep cache minimal: remove any stray files before starting
        notesDir.listFiles()?.forEach { if (it.name != outputFile.name) it.delete() }
        if (outputFile.exists()) outputFile.delete()

        val fos = BufferedOutputStream(FileOutputStream(outputFile), 16384)
        // Reserve 44-byte RIFF/WAV header
        fos.write(ByteArray(44))
        stream = fos
        dataBytesWritten = 0L
    }

    @Synchronized
    fun writeSamples(samples: FloatArray, count: Int) {
        val out = stream ?: return
        val needed = count * 2
        if (pcmShortBuf.size < needed) {
            pcmShortBuf = ByteArray(needed)
        }
        var j = 0
        for (i in 0 until count) {
            val clamped = samples[i].coerceIn(-1f, 1f)
            val s = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767)
            pcmShortBuf[j++] = (s and 0xFF).toByte()
            pcmShortBuf[j++] = ((s ushr 8) and 0xFF).toByte()
        }
        out.write(pcmShortBuf, 0, needed)
        dataBytesWritten += needed
    }

    @Synchronized
    fun stopRecording(): Float {
        val out = stream ?: return 0f
        try {
            out.flush()
            out.close()
        } catch (_: Exception) {
        }
        stream = null
        if (dataBytesWritten <= 0L || !outputFile.exists()) {
            return 0f
        }
        writeWavHeader(outputFile, sampleRate, 1, 16, dataBytesWritten)
        return dataBytesWritten.toFloat() / (sampleRate * 2f)
    }

    fun playPreview(onComplete: () -> Unit) {
        if (!outputFile.exists() || outputFile.length() <= 44L) {
            onComplete()
            return
        }
        stopPlayback()
        playing = true
        val t = Thread({
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(4096)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track.play()
                outputFile.inputStream().use { fis ->
                    fis.skip(44)
                    val chunk = ByteArray(4096)
                    while (playing) {
                        val n = fis.read(chunk)
                        if (n <= 0) break
                        track.write(chunk, 0, n)
                    }
                }
            } catch (_: Exception) {
            } finally {
                playing = false
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
                onComplete()
            }
        }, "ddvc-note-play")
        playThread = t
        t.start()
    }

    fun stopPlayback() {
        playing = false
        playThread?.interrupt()
        playThread = null
    }

    fun buildShareIntent(context: Context): Intent? {
        if (!outputFile.exists() || outputFile.length() <= 44L) return null
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outputFile,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun deleteNote() {
        stopPlayback()
        if (outputFile.exists()) outputFile.delete()
    }

    private fun closeQuietly() {
        try {
            stream?.close()
        } catch (_: Exception) {
        }
        stream = null
    }

    private fun writeWavHeader(file: File, sr: Int, channels: Int, bitsPerSample: Int, dataLen: Long) {
        val totalLen = dataLen + 36L
        val byteRate = sr.toLong() * channels * bitsPerSample / 8L
        val blockAlign = (channels * bitsPerSample / 8)
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.writeBytes("RIFF")
            raf.writeIntLE(totalLen.toInt())
            raf.writeBytes("WAVE")
            raf.writeBytes("fmt ")
            raf.writeIntLE(16)
            raf.writeShortLE(1)
            raf.writeShortLE(channels)
            raf.writeIntLE(sr)
            raf.writeIntLE(byteRate.toInt())
            raf.writeShortLE(blockAlign)
            raf.writeShortLE(bitsPerSample)
            raf.writeBytes("data")
            raf.writeIntLE(dataLen.toInt())
        }
    }

    private fun RandomAccessFile.writeIntLE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }

    private fun RandomAccessFile.writeShortLE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
    }
}
