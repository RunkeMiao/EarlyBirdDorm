package com.xiaocaohub.earlybirddorm

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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

    fun updateAlarmTime(time: String, context: Context) {
        viewModelScope.launch {
            // 时间变化必须重新注册，否则系统里仍按旧时间响
            val updated = repository.updateSettings {
                it.copy(alarmTime = time)
            }

            if (updated.alarmEnabled) {
                AlarmScheduler.scheduleDailyAlarm(
                    context,
                    updated.alarmTime,
                    parseIntCsv(updated.repeatDaysCsv)
                )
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
                AlarmScheduler.scheduleDailyAlarm(
                    context,
                    updated.alarmTime,
                    parseIntCsv(updated.repeatDaysCsv)
                )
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

            if (updated.alarmEnabled) {
                AlarmScheduler.scheduleDailyAlarm(
                    context,
                    updated.alarmTime,
                    parseIntCsv(updated.repeatDaysCsv)
                )
            }
        }
    }

    fun confirmMember(id: Int, context: Context) {
        viewModelScope.launch {
            val current = settings.value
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
            try {
                RingingService.startFromApp(context)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            AlarmScheduler.scheduleReminder(context)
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