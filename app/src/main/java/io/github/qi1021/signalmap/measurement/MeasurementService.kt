package io.github.qi1021.signalmap.measurement

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.qi1021.signalmap.MainActivity
import io.github.qi1021.signalmap.R
import io.github.qi1021.signalmap.SignalMapApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

class MeasurementService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground("准备测量")
        acquireWakeLock()
        if (loopJob == null) {
            loopJob = scope.launch { runLoop() }
        }
        return START_NOT_STICKY
    }

    private suspend fun runLoop() {
        val app = applicationContext as SignalMapApplication
        val container = app.container
        val sessionId = UUID.randomUUID().toString()
        var usedBytes = 0L
        var sampleIndex = 0
        container.measurementRunning.value = true
        try {
            while (scope.isActive) {
                if (wakeLock?.isHeld != true) acquireWakeLock()
                val settings = container.settings.snapshot()
                val capMb = settings.sessionCapMb
                val intervalSec = settings.continuousIntervalSec.coerceIn(5, 300)
                val started = SystemClock.elapsedRealtime()
                val currentIndex = sampleIndex
                sampleIndex += 1
                val outcome = runCatching {
                    container.measurement.measureOnce(
                        sessionId = sessionId,
                        continuous = true,
                        sampleIndex = currentIndex,
                    )
                }
                outcome.onSuccess {
                    usedBytes += it.dataBytes
                    val usedMb = usedBytes / 1_048_576.0
                    notify(
                        "持续测量中 · 每 ${intervalSec} 秒 · ${it.carrier.label} ${it.rat.label}",
                        "已用 %.1f MB / %d MB".format(usedMb, capMb),
                    )
                    if (usedMb >= capMb) {
                        notify("测量已停止", "已达到 %d MB 会话上限".format(capMb))
                        stopSelf()
                        return
                    }
                }.onFailure {
                    notify("测量暂停 · 每 ${intervalSec} 秒", it.message ?: "本次采样失败")
                }
                val elapsed = SystemClock.elapsedRealtime() - started
                delay((intervalSec * 1000L - elapsed).coerceAtLeast(1_000L))
            }
        } finally {
            container.measurementRunning.value = false
        }
    }

    private fun acquireWakeLock() {
        val power = getSystemService(PowerManager::class.java)
        val lock = wakeLock ?: power.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "signal-map:measurement",
        ).apply {
            setReferenceCounted(false)
            wakeLock = this
        }
        if (!lock.isHeld) lock.acquire(10 * 60 * 1000L)
    }

    private fun startInForeground(text: String) {
        val notification = buildNotification("持续测量", text)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            },
        )
    }

    private fun notify(title: String, text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    private fun buildNotification(title: String, text: String): android.app.Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, MeasurementService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_signal)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "停止", stop)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_description)
            },
        )
    }

    override fun onDestroy() {
        (applicationContext as SignalMapApplication).container.measurementRunning.value = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "signal_map_measurement"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "io.github.qi1021.signalmap.STOP_MEASUREMENT"

        fun start(context: Context) {
            val intent = Intent(context, MeasurementService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MeasurementService::class.java))
        }
    }
}
