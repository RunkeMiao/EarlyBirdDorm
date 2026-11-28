
package com.xiaocaohub.earlybirddorm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "EarlyBirdAlarm"

        // 无人确认时最多连响 90 轮（约 90 分钟），避免整夜循环耗电
        private const val MAX_REMINDER_ROUNDS = 90
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i(TAG, "收到系统闹钟广播，action=$action")

        when (action) {
            // 测试闹钟保持纯粹：只验证响铃链路，不改动连坐状态，
            // 否则会清空正在进行的确认记录
            AlarmScheduler.ACTION_TEST_ALARM -> {
                startRingingService(context, action)
            }

            AlarmScheduler.ACTION_DAILY_ALARM -> {
                handleDailyAlarm(
                    context,
                    action,
                    intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
                )
            }

            AlarmScheduler.ACTION_REMINDER_ALARM -> {
                handleReminderAlarm(context, action)
            }

            else -> {
                Log.w(TAG, "未知的闹钟广播，忽略：$action")
            }
        }
    }

    // 每日闹钟：先响铃，再重置连坐状态，并立即续订它自己（多闹钟互不干扰），
    // 这样即使 App 一直不打开，每个闹钟也都会按时响
    private fun handleDailyAlarm(context: Context, alarmAction: String?, alarmId: Long) {
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = AppRepository.getInstance(context)

                // 新的一天：清空昨日确认记录，轮次从 1 重新计数
                val alarm = repository.findAlarm(alarmId)
                if (alarm != null) {
                    startRingingService(context, alarmAction, alarm.isPersonal)
                    if (!alarm.isPersonal) repository.updatePhaseToRinging()
                    // 联机：上报叫醒事件并采用服务端统一会话号——
                    // 两台手机同刻触发时共享同一会话号，确认互认（否则各响各的）
                    if (!alarm.isPersonal) repository.postRingEventToServer(alarmId, alarm.time)

                    if (alarm.enabled) {
                        val scheduled = AlarmScheduler.scheduleAlarm(context, alarm)
                        Log.i(TAG, "闹钟已续订下一次 id=$alarmId：$scheduled")
                    } else {
                        Log.w(TAG, "到点闹钟已停用，只响铃不续订 id=$alarmId")
                    }
                } else {
                    Log.w(TAG, "到点闹钟已删除，只响铃 id=$alarmId")
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    // 提醒闹钟：只有仍在响铃阶段且未全员确认时才继续，
    // 否则终止提醒循环，避免解除后仍然反复响铃
    private fun handleReminderAlarm(context: Context, alarmAction: String?) {
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = AppRepository.getInstance(context)
                val current = repository.getSettings()
                val confirmed = parseStringCsv(current.confirmedIdsCsv)
                val memberCount = repository.memberViews().size

                if (
                    current.phase != AlarmPhase.RINGING.name ||
                    confirmed.size >= memberCount
                ) {
                    Log.i(TAG, "提醒闹钟触发，但连坐已结束，终止提醒循环")
                    return@launch
                }

                if (current.round >= MAX_REMINDER_ROUNDS) {
                    Log.w(TAG, "提醒轮次已达上限 $MAX_REMINDER_ROUNDS，终止本轮连坐")
                    repository.updateSettings {
                        it.copy(
                            phase = AlarmPhase.IDLE.name,
                            statusMessage = "已连响 ${MAX_REMINDER_ROUNDS} 轮仍未全员确认，本轮结束。"
                        )
                    }
                    AlarmScheduler.cancelReminder(context)
                    // 用 STOP_CONFIRMED：STOP 会再排一轮提醒，与终止语义矛盾
                    runCatching {
                        context.startService(
                            Intent(context, RingingService::class.java).apply {
                                action = RingingService.ACTION_STOP_CONFIRMED
                            }
                        )
                    }
                    return@launch
                }

                repository.updateSettings {
                    it.copy(
                        round = it.round + 1,
                        statusMessage =
                            "第 ${it.round + 1} 轮提醒开始，已确认成员记录保留。"
                    )
                }

                // 续订下一次提醒，直到全员确认解除
                AlarmScheduler.scheduleReminder(context)
                startRingingService(context, alarmAction)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun startRingingService(
        context: Context,
        alarmAction: String?,
        personal: Boolean = false
    ) {
        val serviceIntent = Intent(
            context,
            RingingService::class.java
        ).apply {
            action = if (personal) RingingService.ACTION_START_PERSONAL else RingingService.ACTION_START
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(
                    context,
                    serviceIntent
                )
            } else {
                context.startService(serviceIntent)
            }

            Log.i(
                TAG,
                "已请求启动响铃服务，来源=$alarmAction"
            )
        } catch (e: Exception) {
            Log.e(
                TAG,
                "启动响铃服务失败，来源=$alarmAction",
                e
            )
        }
    }
}
