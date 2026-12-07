package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class VideoGenerationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initialNotif = buildProgressNotification(
            contentText = VideoGenerationManager.foregroundNotice.value,
            progressPercent = (VideoGenerationManager.foregroundFraction.value * 100f).toInt().coerceIn(2, 99),
        )
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID_PROGRESS, initialNotif, fgType)

        if (monitorJob?.isActive != true) {
            monitorJob = serviceScope.launch {
                launch {
                    VideoGenerationManager.foregroundNotice.collectLatest { msg ->
                        val pct = (VideoGenerationManager.foregroundFraction.value * 100f).toInt().coerceIn(2, 99)
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        nm?.notify(NOTIFICATION_ID_PROGRESS, buildProgressNotification(msg, pct))
                    }
                }
                launch {
                    VideoGenerationManager.foregroundFraction.collectLatest { frac ->
                        val pct = (frac * 100f).toInt().coerceIn(2, 99)
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        nm?.notify(
                            NOTIFICATION_ID_PROGRESS,
                            buildProgressNotification(VideoGenerationManager.foregroundNotice.value, pct),
                        )
                    }
                }
                VideoGenerationManager.anyJobRunning.collectLatest { running ->
                    if (!running) {
                        val doneMsg = VideoGenerationManager.completionNotificationText.value
                        if (!doneMsg.isNullOrBlank()) {
                            postCompletionNotification(doneMsg)
                            VideoGenerationManager.consumeCompletionNotification()
                        }
                        ServiceCompat.stopForeground(this@VideoGenerationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Proses Pembuatan Video",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Menampilkan progres render video di latar belakang"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildProgressNotification(contentText: String, progressPercent: Int): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("KisahLayar — Membuat Video")
            .setContentText(contentText)
            .setProgress(100, progressPercent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent())
            .build()

    private fun postCompletionNotification(message: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("KisahLayar — Video Siap")
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()
        runCatching { nm.notify(NOTIFICATION_ID_DONE, notif) }
    }

    companion object {
        const val CHANNEL_ID = "kisah_render_channel"
        const val NOTIFICATION_ID_PROGRESS = 4041
        const val NOTIFICATION_ID_DONE = 4042
        const val EXTRA_USER_ID = "userId"
    }
}
