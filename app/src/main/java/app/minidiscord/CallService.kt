package app.minidiscord

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder

class CallService : Service() {
    private var capture: ScreenCapture? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            SHARE -> share(intent)
            STOP_SHARE -> stopShare()
            else -> show(capture != null)
        }
        return START_NOT_STICKY
    }

    private fun share(intent: Intent) {
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(DATA)
        try {
            show(true)
            val manager = getSystemService(MediaProjectionManager::class.java)
            val projection = manager.getMediaProjection(Activity.RESULT_OK, data!!)!!
            capture?.stop()
            capture = ScreenCapture(this, projection) { stopShare() }.also { it.start() }
            Bridge.event?.invoke(if (capture!!.hasAudio) "started-audio" else "started")
        } catch (error: Exception) {
            Bridge.event?.invoke("denied")
            stopShare()
        }
    }

    private fun stopShare() {
        val current = capture
        capture = null
        if (current != null) {
            current.stop()
            Bridge.event?.invoke("stopped")
        }
        show(false)
    }

    private fun show(sharing: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("call", "Chamada", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, "call")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (sharing) "Transmitindo a tela" else "Você está na chamada")
            .setContentIntent(open)
            .setOngoing(true)
        if (sharing) {
            val stop = PendingIntent.getService(this, 1, Intent(this, CallService::class.java).setAction(STOP_SHARE), PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null, "Parar transmissão", stop).build())
        }
        val notification = builder.build()
        if (Build.VERSION.SDK_INT < 29) {
            startForeground(1, notification)
            return
        }
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        if (Build.VERSION.SDK_INT >= 30 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (sharing) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        startForeground(1, notification, type)
    }

    override fun onDestroy() {
        capture?.stop()
        capture = null
    }

    companion object {
        const val SHARE = "share"
        const val STOP_SHARE = "stop_share"
        const val DATA = "data"
    }
}
