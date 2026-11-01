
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

    // 多闹钟列表（按时间排序）
    val alarms: StateFlow<List<AlarmEntity>> = repository.alarmsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private fun reportScheduleFailure(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModelScope.launch {
            repository.updateSettings { it.copy(statusMessage = message) }
        }
    }

    private fun scheduleOrFail(context: Context, alarm: AlarmEntity): Boolean {
        val scheduled = AlarmScheduler.scheduleAlarm(context, alarm)
        if (!scheduled) {
            reportScheduleFailure(
                context,
                "闹钟「${alarm.time}」已保存，但注册失败：请授权「闹钟和提醒」并选择重复日期。"
            )
        }
        return scheduled
    }

    // 供前台返回时补注册：直读数据库注册全部启用闹钟。
    // 不能读界面 StateFlow——冷启动首帧它仍是 initialValue（默认值），
    // 用它注册会把用户真实设置覆盖成默认值
    fun rearmAllAlarms(context: Context) {
        viewModelScope.launch {
            // 联机模式：先刷新账号/宿舍/成员缓存，再拉闹钟配置整表对齐，
            // 最后统一注册——保证宿舍各端的成员与闹钟都与服务端一致
            if (Backend.isRemote) {
                runCatching { Backend.api.refreshCache() }
                val dormId = repository.myDormId()
                if (dormId != null) {
                    when (val r = Backend.api.pullAlarms(dormId)) {
                        is ApiResult.Ok -> if (r.data.isNotEmpty()) {
                            repository.listAllAlarms().forEach {
                                AlarmScheduler.cancelAlarm(context, it.id)
                            }
                            repository.replaceAllAlarms(r.data)
                        }
                        is ApiResult.Err -> Unit
                    }
                }
            }
            repository.listEnabledAlarms().forEach { alarm ->
                scheduleOrFail(context, alarm)
            }
        }
    }

    // 闹钟变更后整表推送到服务端（联机模式；失败静默，下次拉取会回补）
    private fun pushAlarmsToServer() {
        viewModelScope.launch {
            if (!Backend.isRemote) return@launch
            val dormId = repository.myDormId() ?: return@launch
            runCatching { Backend.api.pushAlarms(dormId, repository.listAllAlarms()) }
        }
    }

    // ============ 闹钟 CRUD ============

    fun addAlarm(
        time: String,
        days: Set<Int>,
        label: String,
        enabled: Boolean,
        context: Context
    ) {
        viewModelScope.launch {
            val id = repository.insertAlarm(
                AlarmEntity(
                    time = time,
                    repeatDaysCsv = days.sorted().joinToString(","),
                    enabled = enabled,
                    label = label,
                    isGroupAlarm = true,
                    createdAt = System.currentTimeMillis()
                )
            )
            if (enabled) {
                repository.findAlarm(id)?.let { scheduleOrFail(context, it) }
            }
            pushAlarmsToServer()
        }
    }

    fun updateAlarm(
        id: Long,
        time: String,
        days: Set<Int>,
        label: String,
        enabled: Boolean,
        context: Context
    ) {
        viewModelScope.launch {
            repository.updateAlarm(
                id = id,
                time = time,
                repeatDaysCsv = days.sorted().joinToString(","),
                label = label,
                enabled = enabled,
                isGroupAlarm = true
            )
            val alarm = repository.findAlarm(id) ?: return@launch
            if (alarm.enabled) {
                scheduleOrFail(context, alarm)
            } else {
                AlarmScheduler.cancelAlarm(context, id)
            }
            pushAlarmsToServer()
        }
    }

    fun toggleAlarm(id: Long, enabled: Boolean, context: Context) {
        viewModelScope.launch {
            repository.setAlarmEnabled(id, enabled)
            if (enabled) {
                val alarm = repository.findAlarm(id) ?: return@launch
                scheduleOrFail(context, alarm)
            } else {
                AlarmScheduler.cancelAlarm(context, id)
            }
            pushAlarmsToServer()
        }
    }

    fun deleteAlarm(id: Long, context: Context) {
        viewModelScope.launch {
            repository.deleteAlarm(id)
            AlarmScheduler.cancelAlarm(context, id)
            pushAlarmsToServer()
        }
    }

    // ============ 连坐演示（单机） ============

    // 联机确认同步：响铃期间周期拉取别端确认并合并；
    // 若别端先凑齐全员则本机也要停铃
    // 别端叫醒事件的已处理时间戳（本机发起的不回读）
    @Volatile
    private var lastRingHandled = 0L

    init {
        // 联机成员缓存刷新：别端加入宿舍/退出等变更靠周期拉取收敛到本机。
        // SSE 客户端接入后可替换为实时推送（服务端事件已就绪）
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(30_000)
                if (Backend.isRemote) {
                    runCatching { Backend.api.refreshCache() }
                }
            }
        }
        // 跨端拉铃：别端「开始叫醒测试」/发起叫醒后，本机轮询到事件即本地拉响
        // （与真实到点闹钟同路径：前台响铃 + 每分钟提醒轮询）。
        // 后台进程启动前台服务可能被系统限制（12+）；此时靠真实闹钟路径兜底
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(8000)
                if (!Backend.isRemote) continue
                if (settings.value.phase == AlarmPhase.RINGING.name) continue
                val dormId = repository.myDormId() ?: continue
                when (val r = Backend.api.fetchLatestRing(dormId)) {
                    is ApiResult.Ok -> {
                        val event = r.data ?: continue
                        val fresh = event.triggeredAt > lastRingHandled &&
                            event.triggeredAt >= System.currentTimeMillis() - 120_000
                        if (fresh) {
                            runCatching { handleRemoteRing(event) }
                        }
                    }
                    is ApiResult.Err -> Unit
                }
            }
        }
        viewModelScope.launch {
            var syncJob: kotlinx.coroutines.Job? = null
            settings.collect { s ->
                if (s.phase == AlarmPhase.RINGING.name && Backend.isRemote) {
                    if (syncJob == null) {
                        syncJob = viewModelScope.launch {
                            while (true) {
                                kotlinx.coroutines.delay(6000)
                                val dormId = repository.myDormId() ?: continue
                                // 只认本次响铃会话之后的确认（留 2 分钟时钟容差），
                                // 防止当天早前回合的旧记录泄漏成"自动确认"
                                val since = repository.ringingSessionStart() - 120_000L
                                when (val r =
                                    Backend.api.fetchConfirmedUserIds(dormId, todayString(), since)) {
                                    is ApiResult.Ok -> {
                                        if (repository.mergeConfirmedUserIds(r.data)) {
                                            AlarmScheduler.cancelReminder(getApplication())
                                            runCatching {
                                                getApplication<android.app.Application>().startService(
                                                    Intent(
                                                        getApplication(),
                                                        RingingService::class.java
                                                    ).apply {
                                                        action = RingingService.ACTION_STOP_CONFIRMED
                                                    }
                                                )
                                            }
                                            break
                                        }
                                    }
                                    is ApiResult.Err -> Unit
                                }
                            }
                        }
                    }
                } else if (s.phase != AlarmPhase.RINGING.name) {
                    syncJob?.cancel()
                    syncJob = null
                }
            }
        }
    }

    fun confirmMember(userId: String, context: Context) {
        viewModelScope.launch {
            // 确认读改写收敛在 Repository（全屏响铃页/通知栏共用同一路径）
            val allConfirmed = repository.confirmMember(userId)
            if (allConfirmed) {
                AlarmScheduler.cancelReminder(context)
                context.startService(
                    Intent(context, RingingService::class.java).apply {
                        action = RingingService.ACTION_STOP_CONFIRMED
                    }
                )
            }
        }
    }

    // 别端发起的叫醒：本地拉响（与真实闹钟到点同路径）
    private suspend fun handleRemoteRing(event: RingEvent) {
        lastRingHandled = event.triggeredAt
        repository.updatePhaseToRinging()
        // 用服务端触发时刻对齐所有端的确认会话过滤窗口
        repository.markRingingSessionStart(event.triggeredAt)
        val context = getApplication<Application>()
        RingingService.startFromApp(context)
        AlarmScheduler.scheduleReminder(context)
    }

    fun startSimulation(context: Context) {
        viewModelScope.launch {
            repository.markRingingSessionStart()
            repository.updateSettings {
                it.copy(
                    confirmedIdsCsv = "",
                    round = 1,
                    phase = AlarmPhase.RINGING.name,
                    statusMessage = "第 1 轮真实响铃开始，请全员确认。"
                )
            }
            // 联机模式：通知别端拉铃（服务端 ring 事件，其他手机 8 秒内本地响）
            if (Backend.isRemote) {
                repository.myDormId()?.let { dormId ->
                    runCatching { Backend.api.postRing(dormId, 1, todayString()) }
                }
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
