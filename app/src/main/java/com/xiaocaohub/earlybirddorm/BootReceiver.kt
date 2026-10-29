
package com.xiaocaohub.earlybirddorm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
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
