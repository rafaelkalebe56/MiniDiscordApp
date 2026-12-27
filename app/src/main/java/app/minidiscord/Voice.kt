package app.minidiscord

import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.*
import java.io.File

/** Grava e toca as mensagens de áudio. */
object Voice {
    var recording by mutableStateOf(false)
        private set
    var playing by mutableStateOf("")
        private set
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var started = 0L
    private val file get() = File(Room.app.cacheDir, "recording.m4a")

    fun record() {
        if (recording) return
        stopPlayer()
        // O microfone da chamada fica mudo para os outros enquanto grava.
        Room.rtc.micTrack?.setEnabled(false)
        try {
            val next = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(Room.app)
            else @Suppress("DEPRECATION") MediaRecorder()
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioEncodingBitRate(64_000)
            next.setAudioSamplingRate(44_100)
            next.setMaxDuration(60_000)
            next.setOutputFile(file.absolutePath)
            next.prepare()
            next.start()
            recorder = next
            started = SystemClock.elapsedRealtime()
            recording = true
            Room.typing(false, true)
        } catch (error: Exception) {
            finish()
            Room.toast("Não foi possível gravar o áudio.")
        }
    }

    fun stop(send: Boolean) {
        if (!recording) return
        val seconds = minOf(60.0, (SystemClock.elapsedRealtime() - started) / 1000.0)
        val saved = try {
            recorder?.stop()
            true
        } catch (error: RuntimeException) {
            false
        }
        finish()
        if (send && saved && seconds >= 0.5) Room.sendAudio(file.readBytes(), seconds)
    }

    private fun finish() {
        recorder?.release()
        recorder = null
        recording = false
        Room.rtc.micTrack?.setEnabled(!Room.micMuted)
        Room.typing(false, false)
    }

    fun toggle(messageId: String) {
        if (playing == messageId) return stopPlayer()
        stopPlayer()
        playing = messageId
        Room.launch {
            val data = Api.bytes("/api/audio/$messageId")
            if (playing != messageId) return@launch
            val audio = File(Room.app.cacheDir, "playing")
            audio.writeBytes(data)
            val next = MediaPlayer()
            player = next
            next.setDataSource(audio.absolutePath)
            next.setOnCompletionListener { stopPlayer() }
            next.prepare()
            next.start()
        }
    }

    fun stopIf(messageId: String) {
        if (playing == messageId) stopPlayer()
    }

    private fun stopPlayer() {
        player?.release()
        player = null
        playing = ""
    }

    fun stopAll() {
        stop(false)
        stopPlayer()
    }
}
