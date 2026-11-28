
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
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RingingService : Service() {

    companion object {
        const val ACTION_START =
            "com.xiaocaohub.earlybirddorm.START_RINGING"

        const val ACTION_STOP =
            "com.xiaocaohub.earlybirddorm.STOP_RINGING"
            
        const val ACTION_STOP_CONFIRMED =
            "com.xiaocaohub.earlybirddorm.STOP_CONFIRMED"
        const val ACTION_START_PERSONAL = "com.xiaocaohub.earlybirddorm.START_PERSONAL_RINGING"
        const val ACTION_STOP_PERSONAL = "com.xiaocaohub.earlybirddorm.STOP_PERSONAL_RINGING"

        // 一名成员确认清醒（全屏响铃页/通知栏「我已清醒」共用），全员确认时停铃。
        // memberId 为 null 表示确认本人（按成员视图解析）
        const val ACTION_CONFIRM =
            "com.xiaocaohub.earlybirddorm.CONFIRM_MEMBER"
        const val EXTRA_MEMBER_ID = "member_id"

        private const val CHANNEL_ID = "early_bird_alarm"
        private const val NOTIFICATION_ID = 8102

        // 供 UI 判断响铃服务是否正在播放，避免暂停后被重新拉响
        @Volatile
        var isPlaying: Boolean = false
            private set

        // 用户在通知栏/应用内主动暂停本轮后置位，提醒闹钟重新拉响时清除
        @Volatile
        var isPausedByUser: Boolean = false
            private set

        @Volatile
        var isPersonalRinging: Boolean = false
            private set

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

        fun stopPersonalFromApp(context: Context) {
            context.startService(Intent(context, RingingService::class.java).apply {
                action = ACTION_STOP_PERSONAL
            })
        }

        // 确认一名成员清醒；memberId 为 null 时确认本人
        fun confirmMember(context: Context, memberId: String? = null) {
            val intent = Intent(context, RingingService::class.java).apply {
                action = ACTION_CONFIRM
                memberId?.let { putExtra(EXTRA_MEMBER_ID, it) }
            }
            context.startService(intent)
        }
    }

    private var player: MediaPlayer? = null
    private var personalSession = false

    // 响铃伴随效果：振动（静音模式也要能叫醒）+ 渐进音量（20 秒从 25% 升满）
    private var vibrator: Vibrator? = null
    private var volumeRampJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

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
                isPausedByUser = true
                AlarmScheduler.scheduleReminder(this)
                stopRinging()
                return START_NOT_STICKY
            }

            ACTION_STOP_PERSONAL -> {
                personalSession = false
                isPersonalRinging = false
                stopRinging()
                return START_NOT_STICKY
            }

            ACTION_STOP_CONFIRMED -> {
                // 全员确认：取消未来提醒，并停止当前响铃
                AlarmScheduler.cancelReminder(this)
                stopRinging()
                return START_NOT_STICKY
            }

            ACTION_CONFIRM -> {
                // 成员确认清醒：确认读改写在 IO，全员确认才停铃。
                // 未带 EXTRA_MEMBER_ID 时确认本人（按成员视图解析真实/演示身份）
                val memberId = intent.getStringExtra(EXTRA_MEMBER_ID)
                CoroutineScope(Dispatchers.IO).launch {
                    val repository = AppRepository.getInstance(this@RingingService)
                    val userId = memberId
                        ?: repository.memberViews().firstOrNull { it.isMe }?.id
                        ?: return@launch
                    val allConfirmed = repository.confirmMember(userId)
                    if (allConfirmed) {
                        AlarmScheduler.cancelReminder(this@RingingService)
                        withContext(Dispatchers.Main) { stopRinging() }
                    }
                }
                return START_NOT_STICKY
            }

            ACTION_START -> {
                personalSession = false
                isPersonalRinging = false
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification()
                )

                startRinging()

                runCatching {
                    startActivity(
                        Intent(this, RingingActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }

            ACTION_START_PERSONAL -> {
                personalSession = true
                isPersonalRinging = true
                // 先进入前台，再执行较长时间的播放任务。
                isPausedByUser = false
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification()
                )

                startRinging()

                // 拉起全屏响铃页（锁屏亮屏大按钮）；个别 ROM 受后台启动限制时
                // 静默失败，通知栏操作仍然可用
                runCatching {
                    startActivity(
                        Intent(this, RingingActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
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
            onPlaybackFailed("系统没有可用的闹钟铃声")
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
                    onPlaybackFailed("铃声播放出错")
                    true
                }

                prepare()
                start()
            }
            isPlaying = true
            startRingingEffects()
        } catch (e: Exception) {
            e.printStackTrace()
            onPlaybackFailed("铃声播放失败")
        }
    }

    // 振动 + 渐进音量：夜间静音也要能叫醒；音量 20 秒从 25% 升到 100%，
    // 给"马上能醒"的人留出低冲击窗口
    private fun startRingingEffects() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        this.vibrator = vibrator
        runCatching {
            vibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 900, 900), 0)
            )
        }

        volumeRampJob?.cancel()
        volumeRampJob = serviceScope.launch {
            val steps = 20
            for (i in 0..steps) {
                val gain = 0.25f + 0.75f * (i.toFloat() / steps)
                player?.setVolume(gain, gain)
                if (i < steps) delay(1000)
            }
        }
    }

    // 响铃失败不能无声退出：保留错误通知并续订提醒，
    // 连坐流程仍会推进，避免闹钟悄悄死掉
    private fun onPlaybackFailed(reason: String) {
        releasePlayer()

        if (!personalSession) AlarmScheduler.scheduleReminder(this)

        val manager = getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("早八闹钟 · 响铃异常")
                .setContentText("$reason，请打开应用处理。")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(
                    PendingIntent.getActivity(
                        this,
                        8104,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .build()
        )

        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(
            this,
            RingingService::class.java
        ).apply {
            action = if (personalSession) ACTION_STOP_PERSONAL else ACTION_STOP
        }

        val stopPendingIntent = PendingIntent.getService(
            this,
            8103,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val confirmIntent = Intent(
            this,
            RingingService::class.java
        ).apply {
            // 不带成员 id：ACTION_CONFIRM 解析为本人
            action = ACTION_CONFIRM
        }

        val confirmPendingIntent = PendingIntent.getService(
            this,
            8105,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        // 响铃中点通知/全屏意图都进全屏响铃页（大按钮操作），而非主界面
        val openIntent = Intent(
            this,
            RingingActivity::class.java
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
                if (personalSession) "停止闹钟" else "暂时停止本轮",
                stopPendingIntent
            )
            .apply {
                if (!personalSession) addAction(
                android.R.drawable.ic_menu_today,
                "我已清醒",
                confirmPendingIntent
                )
            }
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
        isPlaying = false
        volumeRampJob?.cancel()
        volumeRampJob = null
        runCatching { vibrator?.cancel() }
        vibrator = null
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
        isPersonalRinging = false
        releasePlayer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
