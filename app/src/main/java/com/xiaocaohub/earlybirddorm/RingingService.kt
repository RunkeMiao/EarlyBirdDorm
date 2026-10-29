
package com.xiaocaohub.earlybirddorm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.os.IBinder
import androidx.core.app.NotificationCompat

class RingingService : Service() {

    companion object {
        const val ACTION_START =
            "com.xiaocaohub.earlybirddorm.START_RINGING"

        const val ACTION_STOP =
            "com.xiaocaohub.earlybirddorm.STOP_RINGING"
            
        const val ACTION_STOP_CONFIRMED =
            "com.xiaocaohub.earlybirddorm.STOP_CONFIRMED"

        private const val CHANNEL_ID = "early_bird_alarm"
        private const val NOTIFICATION_ID = 8102

        fun startFromApp(context: Context) {
            val intent = Intent(context, RingingService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopFromApp(context: Context) {
            val intent = Intent(context, RingingService::class.java).apply {
                action = ACTION_STOP
            }
            // Called from the visible app; the notification also has a stop action.
            context.startService(intent)
        }
    }

    private var player: MediaPlayer? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        when (intent?.action) {

            ACTION_STOP -> {
                // 暂停当前响铃，但尚未全员确认，安排一分钟后提醒
                AlarmScheduler.scheduleReminder(this)
                stopRinging()
                return START_NOT_STICKY
            }

            ACTION_STOP_CONFIRMED -> {
                // 全员确认：取消未来提醒，并停止当前响铃
                AlarmScheduler.cancelReminder(this)
                stopRinging()
                return START_NOT_STICKY
            }


            ACTION_START -> {
                // 先进入前台，再执行较长时间的播放任务。
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification()
                )

                startRinging()
            }

            else -> return START_NOT_STICKY
        }

        return START_NOT_STICKY
    }

    private fun startRinging() {
        if (player?.isPlaying == true) return

        releasePlayer()

        val uri = RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_ALARM
        ) ?: RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_RINGTONE
        )

        if (uri == null) {
            stopRinging()
            return
        }

        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )

                setDataSource(this@RingingService, uri)
                isLooping = true

                setOnErrorListener { _, _, _ ->
                    stopRinging()
                    true
                }

                prepare()
                start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            stopRinging()
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(
            this,
            RingingService::class.java
        ).apply {
            action = ACTION_STOP
        }

        val stopPendingIntent = PendingIntent.getService(
            this,
            8103,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(
            this,
            MainActivity::class.java
        )

        val openPendingIntent = PendingIntent.getActivity(
            this,
            8104,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("早八闹钟 · 闹钟响铃中")
            .setContentText("请起床，并在应用内完成清醒确认。")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setFullScreenIntent(openPendingIntent, true)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                "暂时停止本轮",
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "早八闹钟",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "用于显示闹钟响铃状态"
            }

            val manager = getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun stopRinging() {
        releasePlayer()

        val manager = getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.cancel(NOTIFICATION_ID)

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        player?.let {
            try {
                if (it.isPlaying) {
                    it.stop()
                }
            } catch (_: Exception) {
            }

            it.release()
        }

        player = null
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
