package com.xiaocaohub.earlybirddorm

import android.app.Application
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository.getInstance(application)

    val settings: StateFlow<AppSettingsEntity> = repository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = AppSettingsEntity()
        )

    // Room 首次真实数据到位前为 false：UI 据此屏蔽默认值占位渲染，
    // 避免冷启动闪现 07:00 再跳到真实时间
    val settingsLoaded: StateFlow<Boolean> = repository.settingsFlow
        .map { true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    private fun reportScheduleFailure(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModelScope.launch {
            repository.updateSettings { it.copy(statusMessage = message) }
        }
    }

    // 供前台返回时补注册：必须直读数据库，不能读 StateFlow——
    // 冷启动首帧时 StateFlow 仍是 initialValue（默认 07:00），
    // 用它注册会把用户真实设置覆盖成默认值
    fun rearmDailyAlarm(context: Context) {
        viewModelScope.launch {
            val current = repository.getSettings()
            if (!current.alarmEnabled) return@launch

            val scheduled = AlarmScheduler.scheduleDailyAlarm(
                context,
                current.alarmTime,
                parseIntCsv(current.repeatDaysCsv)
            )
            if (!scheduled) {
                reportScheduleFailure(context, "闹钟补注册失败：请授权「闹钟和提醒」权限。")
            }
        }
    }

    fun updateAlarmTime(time: String, context: Context) {
        viewModelScope.launch {
            // 时间变化必须重新注册，否则系统里仍按旧时间响
            val updated = repository.updateSettings {
                it.copy(alarmTime = time)
            }

            if (updated.alarmEnabled) {
                val scheduled = AlarmScheduler.scheduleDailyAlarm(
                    context,
                    updated.alarmTime,
                    parseIntCsv(updated.repeatDaysCsv)
                )
                if (!scheduled) {
                    reportScheduleFailure(context, "闹钟时间已保存，但注册失败：请检查精确闹钟权限或重复日期。")
                }
            }
        }
    }

    fun updateAlarmEnabled(enabled: Boolean, context: Context) {
        viewModelScope.launch {
            // 用保存后的最新实体注册，不能读界面 StateFlow，
            // 它在写入返回后可能尚未刷新
            val updated = repository.updateSettings {
                it.copy(alarmEnabled = enabled)
            }

            if (updated.alarmEnabled) {
                val scheduled = AlarmScheduler.scheduleDailyAlarm(
                    context,
                    updated.alarmTime,
                    parseIntCsv(updated.repeatDaysCsv)
                )
                if (!scheduled) {
                    reportScheduleFailure(context, "开关已打开，但闹钟注册失败：请授权「闹钟和提醒」并选择重复日期。")
                }
            } else {
                AlarmScheduler.cancelDailyAlarm(context)
            }
        }
    }

    fun updateRepeatDays(days: Set<Int>, context: Context) {
        viewModelScope.launch {
            val updated = repository.updateSettings {
                it.copy(repeatDaysCsv = days.sorted().joinToString(","))
            }

            if (updated.alarmEnabled && days.isNotEmpty()) {
                val scheduled = AlarmScheduler.scheduleDailyAlarm(
                    context,
                    updated.alarmTime,
                    parseIntCsv(updated.repeatDaysCsv)
                )
                if (!scheduled) {
                    reportScheduleFailure(context, "重复日期已保存，但注册失败：请检查精确闹钟权限。")
                }
            }
        }
    }

    fun confirmMember(id: Int, context: Context) {
        viewModelScope.launch {
            // 以数据库为准：StateFlow 可能尚未反映广播线程的最新写入
            val current = repository.getSettings()
            if (current.phase != AlarmPhase.RINGING.name) return@launch

            val currentConfirmedIds = parseIntCsv(current.confirmedIdsCsv)

            if (id in currentConfirmedIds) return@launch

            val updatedIds = currentConfirmedIds + id
            val isAllConfirmed = updatedIds.size == DemoMembers.size

            repository.updateSettings { 
                it.copy(
                    confirmedIdsCsv = updatedIds.sorted().joinToString(","),
                    phase = if (isAllConfirmed) AlarmPhase.RESOLVED.name else it.phase,
                    statusMessage = if (isAllConfirmed) {
                        "四名成员全部确认，闹钟已解除！"
                    } else {
                        val name = DemoMembers.first { m -> m.id == id }.name
                        "$name 已确认，还差 ${DemoMembers.size - updatedIds.size} 人。"
                    }
                )
            }

            if (isAllConfirmed) {
                AlarmScheduler.cancelReminder(context)
                context.startService(
                    Intent(context, RingingService::class.java).apply {
                        action = RingingService.ACTION_STOP_CONFIRMED
                    }
                )
            }
        }
    }

    fun startSimulation(context: Context) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    confirmedIdsCsv = "",
                    round = 1,
                    phase = AlarmPhase.RINGING.name,
                    statusMessage = "第 1 轮真实响铃开始，请全员确认。"
                )
            }
            val started = runCatching {
                RingingService.startFromApp(context)
            }.isSuccess
            val reminderScheduled = AlarmScheduler.scheduleReminder(context)
            if (!started || !reminderScheduled) {
                reportScheduleFailure(
                    context,
                    when {
                        !started -> "响铃服务启动失败，请检查通知权限。"
                        else -> "响铃已开始，但定时提醒注册失败：请授权「闹钟和提醒」。"
                    }
                )
            }
        }
    }

    fun resetSimulation(context: Context) {
        viewModelScope.launch {
            repository.resetState()
            AlarmScheduler.cancelReminder(context)
            RingingService.stopFromApp(context)
        }
    }
}