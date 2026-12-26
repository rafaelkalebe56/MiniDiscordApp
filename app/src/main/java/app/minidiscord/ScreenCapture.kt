package app.minidiscord

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread
import kotlin.math.max

class ScreenCapture(
    private val context: Context,
    private val projection: MediaProjection,
    private val ended: () -> Unit,
) {
    private val worker = HandlerThread("screen").apply { start() }
    private val handler = Handler(worker.looper)
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var record: AudioRecord? = null
    private var audioThread: Thread? = null
    @Volatile private var running = true
    private var lastFrame = 0L
    private var held: Image? = null
    private val flush = Runnable { emit() }
    var hasAudio = false
        private set

    fun start() {
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Handler(context.mainLooper).post { if (running) ended() }
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                if (running) resize(width, height)
            }
        }, handler)
        val metrics = context.resources.displayMetrics
        resize(metrics.widthPixels, metrics.heightPixels)
        startAudio()
    }

    private fun resize(sourceWidth: Int, sourceHeight: Int) {
        val scale = minOf(1f, 1600f / max(sourceWidth, sourceHeight))
        val width = (sourceWidth * scale).toInt() / 2 * 2
        val height = (sourceHeight * scale).toInt() / 2 * 2
        handler.removeCallbacks(flush)
        held?.close()
        held = null
        val next = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        next.setOnImageAvailableListener({ send(it) }, handler)
        val current = display
        if (current == null) {
            display = projection.createVirtualDisplay(
                "minidiscord", width, height, context.resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, next.surface, null, handler,
            )
        } else {
            current.resize(width, height, context.resources.displayMetrics.densityDpi)
            current.surface = next.surface
        }
        reader?.close()
        reader = next
    }

    private fun send(source: ImageReader) {
        val image = try { source.acquireLatestImage() } catch (error: IllegalStateException) { null } ?: return
        held?.close()
        held = image
        emit()
    }

    // Guarda o quadro mais novo até dar para enviar, para a imagem final não se perder.
    private fun emit() {
        handler.removeCallbacks(flush)
        val image = held ?: return
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        val wait = lastFrame + (if (Bridge.videoReady) 66 else 1000) - now
        if (wait > 0) {
            handler.postDelayed(flush, minOf(wait, 66))
            return
        }
        held = null
        image.use {
            val plane = it.planes[0]
            val full = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, it.height, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(plane.buffer)
            val bitmap = Bitmap.createBitmap(full, 0, 0, it.width, it.height)
            val output = ByteArrayOutputStream()
            output.write(0)
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output)
            if (bitmap !== full) bitmap.recycle()
            full.recycle()
            lastFrame = now
            Bridge.videoReady = false
            Bridge.frame?.invoke(output.toByteArray())
        }
    }

    private fun startAudio() {
        if (Build.VERSION.SDK_INT < 29) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        try {
            val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .excludeUid(Process.myUid())
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val created = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(38400)
                .setAudioPlaybackCaptureConfig(config)
                .build()
            created.startRecording()
            record = created
            hasAudio = true
            audioThread = thread {
                val buffer = ByteArray(9601)
                while (running) {
                    val count = created.read(buffer, 1, 9600)
                    if (count <= 0) break
                    buffer[0] = 1
                    Bridge.frame?.invoke(buffer.copyOf(count + 1))
                }
            }
        } catch (error: Exception) {
            hasAudio = false
        }
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { record?.stop() }
        audioThread?.join(500)
        record?.release()
        display?.release()
        projection.stop()
        handler.post {
            handler.removeCallbacks(flush)
            held?.close()
            held = null
            reader?.close()
            worker.quitSafely()
        }
    }
}
