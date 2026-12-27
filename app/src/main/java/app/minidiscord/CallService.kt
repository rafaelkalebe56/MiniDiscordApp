package app.minidiscord

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Mantém a chamada e a transmissão vivas com o app em segundo plano. */
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Room.init(application)
        when (intent?.action) {
            SHARE -> {
                val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(DATA, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(DATA)
                if (data != null && show(true)) Room.startCapture(data)
            }
            STOP_SHARE -> {
                Room.stopShare()
                show(false)
            }
            else -> show(Room.sharing)
        }
        return START_NOT_STICKY
    }

    private fun show(sharing: Boolean): Boolean {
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
        return try {
            if (Build.VERSION.SDK_INT < 29) startForeground(1, notification)
            else {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (Build.VERSION.SDK_INT >= 30 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                if (sharing) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                startForeground(1, notification, type)
            }
            true
        } catch (error: Exception) {
            Room.toast("O Android não permitiu manter a chamada em segundo plano.")
            false
        }
    }

    companion object {
        private const val SHARE = "share"
        private const val STOP_SHARE = "stop_share"
        private const val DATA = "data"

        private fun intent(context: Context) = Intent(context, CallService::class.java)

        fun start(context: Context) {
            try { context.startForegroundService(intent(context)) } catch (error: Exception) { }
        }

        fun share(context: Context, permission: Intent) {
            context.startForegroundService(intent(context).setAction(SHARE).putExtra(DATA, permission))
        }

        fun stop(context: Context) {
            context.stopService(intent(context))
        }
    }
}
