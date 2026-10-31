
package com.xiaocaohub.earlybirddorm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// 设备重启或应用更新后，AlarmManager 中的闹钟会全部丢失，
// 必须在这里根据数据库保存的设置重新注册
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "EarlyBirdBoot"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action

        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        // BOOT_COMPLETED 能送达即证明自启动链路正常，第一时间记录本轮开机计数，
        // 供权限门槛做结果验证（isAutoStartSatisfied）。MY_PACKAGE_REPLACED
        // 不记录：普通广播不受自启动限制，它能收到不能证明重启后也能收到
        if (action == Intent.ACTION_BOOT_COMPLETED) {
            val bootCount = currentBootCount(context)
            if (bootCount >= 0) {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit { putInt(KEY_LAST_BOOT_HANDLED_COUNT, bootCount) }
                Log.i(TAG, "已记录本轮开机计数：$bootCount")
            }
        }

        Log.i(TAG, "收到开机/应用更新事件，尝试恢复每日闹钟，action=$action")

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val saved = AppRepository.getInstance(context)
                    .getSettings()

                if (saved.alarmEnabled) {
                    val scheduled = AlarmScheduler.scheduleDailyAlarm(
                        context,
                        saved.alarmTime,
                        parseIntCsv(saved.repeatDaysCsv)
                    )
                    Log.i(TAG, "每日闹钟恢复结果：$scheduled")
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
