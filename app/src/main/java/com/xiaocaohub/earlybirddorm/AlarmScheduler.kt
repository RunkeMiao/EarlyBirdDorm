
package com.xiaocaohub.earlybirddorm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.util.Log
import java.util.Calendar

// App 内的星期编号：周一=1 ... 周日=7
internal fun appDayOfWeek(calendar: Calendar): Int =
    when (calendar.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        else -> 7
    }

// 计算从 now 开始、与 repeatDays 匹配的下一个触发时刻（必须严格晚于 now）。
// 抽取为纯函数以便单元测试；找不到返回 null。
internal fun nextDailyTrigger(
    now: Calendar,
    hour: Int,
    minute: Int,
    repeatDays: Set<Int>
): Long? {
    for (offset in 0..7) {
        val candidate = (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, offset)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (
            appDayOfWeek(candidate) in repeatDays &&
            candidate.timeInMillis > now.timeInMillis
        ) {
            return candidate.timeInMillis
        }
    }

    return null
}

object AlarmScheduler {

    private const val TAG = "EarlyBirdAlarm"

    const val ACTION_TEST_ALARM =
        "com.xiaocaohub.earlybirddorm.TEST_ALARM"
    const val ACTION_DAILY_ALARM =
        "com.xiaocaohub.earlybirddorm.DAILY_ALARM"
    const val ACTION_REMINDER_ALARM =
        "com.xiaocaohub.earlybirddorm.REMINDER_ALARM"

    private const val TEST_REQUEST_CODE = 8101
    private const val DAILY_REQUEST_CODE = 8105
    private const val REMINDER_REQUEST_CODE = 8106

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }

        val manager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        return manager.canScheduleExactAlarms()
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
            ).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            context.startActivity(intent)
        }
    }

    fun scheduleTestAlarm(
        context: Context,
        delayMillis: Long = 60_000L
    ): Boolean {
        val result = scheduleExact(
            context,
            System.currentTimeMillis() + delayMillis.coerceAtLeast(5_000L),
            pendingIntent(context, ACTION_TEST_ALARM, TEST_REQUEST_CODE),
            "TEST"
        )

        Log.i(TAG, "测试闹钟安排结果：$result")
        return result
    }

    fun scheduleDailyAlarm(
        context: Context,
        time: String,
        repeatDays: Set<Int>
    ): Boolean {
        cancelDailyAlarm(context)

        if (!canScheduleExact(context) || repeatDays.isEmpty()) {
            Log.w(TAG, "每日闹钟未安排：精确闹钟权限不足或未选择重复日期")
            return false
        }

        val parts = time.split(":")
        val hour = parts.getOrNull(0)
            ?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = parts.getOrNull(1)
            ?.toIntOrNull()?.coerceIn(0, 59) ?: 0

        val triggerAt = nextDailyTrigger(
            Calendar.getInstance(),
            hour,
            minute,
            repeatDays
        )

        if (triggerAt == null) {
            Log.w(TAG, "没有找到符合条件的下一次每日闹钟时间")
            return false
        }

        val result = scheduleExact(
            context,
            triggerAt,
            pendingIntent(
                context,
                ACTION_DAILY_ALARM,
                DAILY_REQUEST_CODE
            ),
            "DAILY"
        )

        Log.i(TAG, "每日闹钟安排结果：$result，触发时间=$triggerAt")
        return result
    }

    fun scheduleReminder(
        context: Context,
        delayMillis: Long = 60_000L
    ): Boolean {
        val targetTime =
            System.currentTimeMillis() + delayMillis.coerceAtLeast(5_000L)

        Log.i(
            TAG,
            "准备安排一分钟提醒，目标时间=${targetTime}"
        )

        val result = scheduleExact(
            context,
            targetTime,
            pendingIntent(
                context,
                ACTION_REMINDER_ALARM,
                REMINDER_REQUEST_CODE
            ),
            "REMINDER"
        )

        Log.i(TAG, "一分钟提醒安排结果：$result")
        return result
    }

    fun cancelTestAlarm(context: Context) {
        cancel(context, ACTION_TEST_ALARM, TEST_REQUEST_CODE)
    }

    fun cancelDailyAlarm(context: Context) {
        cancel(context, ACTION_DAILY_ALARM, DAILY_REQUEST_CODE)
    }

    fun cancelReminder(context: Context) {
        cancel(context, ACTION_REMINDER_ALARM, REMINDER_REQUEST_CODE)
    }

    private fun scheduleExact(
        context: Context,
        atMillis: Long,
        pi: PendingIntent,
        label: String
    ): Boolean {
        if (!canScheduleExact(context)) {
            Log.e(TAG, "$label 安排失败：系统未授予精确闹钟权限")
            return false
        }

        val manager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        return try {
            val showIntent = Intent(context, MainActivity::class.java)
            val showPendingIntent = PendingIntent.getActivity(
                context,
                8107,
                showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            
            manager.setAlarmClock(
                AlarmManager.AlarmClockInfo(atMillis, showPendingIntent),
                pi
            )

            Log.i(TAG, "$label 已提交系统闹钟，触发时间=$atMillis")
            true
        } catch (e: Exception) {
            Log.e(TAG, "$label 安排失败", e)
            false
        }
    }

    private fun cancel(
        context: Context,
        action: String,
        requestCode: Int
    ) {
        val manager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        manager.cancel(pendingIntent(context, action, requestCode))
        Log.i(TAG, "已取消闹钟：$action")
    }

    private fun pendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(
            context,
            AlarmReceiver::class.java
        ).apply {
            this.action = action
        }

        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )
    }
}
