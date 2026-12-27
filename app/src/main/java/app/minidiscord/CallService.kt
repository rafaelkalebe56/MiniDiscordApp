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
            MIC -> Bridge.event?.invoke("toggle-mic")
            AUDIO -> Bridge.event?.invoke("toggle-audio")
            LEAVE -> Bridge.event?.invoke("leave")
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
        val repost = PendingIntent.getService(this, 2, Intent(this, CallService::class.java).setAction(REFRESH), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, "call")
            .setDeleteIntent(repost)
            .setOnlyAlertOnce(true)
            .addAction(action(3, MIC, if (Bridge.micMuted) "Ligar mic" else "Silenciar"))
            .addAction(action(4, AUDIO, if (Bridge.audioMuted) "Ligar som" else "Mutar som"))
            .addAction(action(5, LEAVE, "Sair"))
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (sharing) "Transmitindo a tela" else "Você está na chamada")
            .setContentIntent(open)
            .setOngoing(true)
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (sharing) {
            manager.notify(2, Notification.Builder(this, "call")
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Sua tela está sendo transmitida")
                .setDeleteIntent(repost)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .addAction(action(1, STOP_SHARE, "Parar transmissão"))
                .build())
        } else manager.cancel(2)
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

    private fun action(code: Int, name: String, label: String): Notification.Action {
        val intent = PendingIntent.getService(this, code, Intent(this, CallService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, label, intent).build()
    }

    override fun onDestroy() {
        getSystemService(NotificationManager::class.java).cancel(2)
        capture?.stop()
        capture = null
    }

    companion object {
        const val SHARE = "share"
        const val STOP_SHARE = "stop_share"
        const val DATA = "data"
        const val MIC = "mic"
        const val AUDIO = "audio"
        const val LEAVE = "leave"
        const val REFRESH = "refresh"
    }
}
