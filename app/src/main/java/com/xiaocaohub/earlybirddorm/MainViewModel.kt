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
            // 联机模式：拉闹钟配置整表对齐并统一注册
            if (Backend.isRemote) {
                val dormId = repository.myDormId()
                if (dormId != null) {
                    when (val r = Backend.api.pullAlarms(dormId)) {
                        is ApiResult.Ok -> {
                            if (r.data.isEmpty()) {
                                // 服务端还没有闹钟（同步功能上线前创建的本地闹钟）：
                                // 引导推送本地配置作为初始值，之后各端以服务端为准
                                val local = repository.syncableAlarms()
                                if (local.isNotEmpty()) {
                                    runCatching { Backend.api.pushAlarms(dormId, local) }
                                }
                            } else {
                                // 并发安全保护：在遍历时不依赖实时的 MutableList 或者被破坏的游标
                                val existingAlarms = repository.syncableAlarms().toList()
                                existingAlarms.forEach {
                                    AlarmScheduler.cancelAlarm(context, it.id)
                                }
                                repository.replaceAllAlarms(r.data)
                            }
                        }
                        is ApiResult.Err -> Unit
                    }
                }
            }
            // 安全调度新的可用闹钟
            val enabledAlarms = repository.listEnabledAlarms().toList()
            enabledAlarms.forEach { alarm ->
                scheduleOrFail(context, alarm)
            }
        }
    }
    private var pushAlarmJob: kotlinx.coroutines.Job? = null
    // 闹钟变更后整表推送到服务端（联机模式；失败静默，下次拉取会回补）
    private fun pushAlarmsToServer() {
        pushAlarmJob?.cancel()
        pushAlarmJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300) // 300ms 防抖
            if (!Backend.isRemote) return@launch
            val dormId = repository.myDormId() ?: return@launch
            // 直接将本地最新全量闹钟推送到服务器，确保本地刚添加的闹钟不会被旧的远端数据冲掉
            runCatching { Backend.api.pushAlarms(dormId, repository.syncableAlarms()) }
        }
    }
    // ============ 闹钟 CRUD ============
    fun addAlarm(time: String, days: Set<Int>, label: String, enabled: Boolean, context: Context, personal: Boolean = false) {
        viewModelScope.launch {
            if (!personal && (!repository.isCurrentOwner() || repository.myDormId() == null)) return@launch
            val id = repository.insertAlarm(AlarmEntity(time=time, repeatDaysCsv=days.sorted().joinToString(","), enabled=enabled, label=label, isGroupAlarm=!personal, isPersonal=personal, createdAt=System.currentTimeMillis()))
            if (enabled) repository.findAlarm(id)?.let { scheduleOrFail(context, it) }
            if (!personal) pushAlarmsToServer()
        }
    }
    fun updateAlarm(id: Long, time: String, days: Set<Int>, label: String, enabled: Boolean, context: Context, personal: Boolean = false) {
        viewModelScope.launch {
            val old = repository.findAlarm(id) ?: return@launch
            if (old.isPersonal != personal) return@launch
            if (!personal && (!repository.isCurrentOwner() || repository.myDormId() == null)) return@launch
            if (personal) repository.updatePersonalAlarm(id, time, days.sorted().joinToString(","), label, enabled)
            else repository.updateAlarm(id, time, days.sorted().joinToString(","), label, enabled, true)
            val alarm = repository.findAlarm(id) ?: return@launch
            if (alarm.enabled) scheduleOrFail(context, alarm) else AlarmScheduler.cancelAlarm(context, id)
            if (!personal) pushAlarmsToServer()
        }
    }
    fun toggleAlarm(id: Long, enabled: Boolean, context: Context) {
        viewModelScope.launch {
            val existing = repository.findAlarm(id) ?: return@launch
            if (!existing.isPersonal && (!repository.isCurrentOwner() || repository.myDormId() == null)) return@launch
            repository.setAlarmEnabled(id, enabled)
            val alarm = repository.findAlarm(id) ?: return@launch
            if (alarm.enabled) scheduleOrFail(context, alarm) else AlarmScheduler.cancelAlarm(context, id)
            if (!alarm.isPersonal) pushAlarmsToServer()
        }
    }
    fun deleteAlarm(id: Long, context: Context) {
        viewModelScope.launch {
            val existing = repository.findAlarm(id) ?: return@launch
            if (!existing.isPersonal && (!repository.isCurrentOwner() || repository.myDormId() == null)) return@launch
            repository.deleteAlarm(id)
            AlarmScheduler.cancelAlarm(context, id)
            if (Backend.isRemote && !existing.isPersonal) {
                val dormId = repository.myDormId() ?: return@launch
                runCatching { Backend.api.pushAlarms(dormId, repository.syncableAlarms()) }
            }
        }
    }
    // 联机确认同步：响铃期间周期拉取别端确认并合并；
    // SSE 长连接任务与所连宿舍（已处理叫醒时间戳持久化在 AppRepository）
    @Volatile
    private var sseJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var sseDormId: String? = null
    init {
        // SSE 实时事件（联机）：叫醒/确认/成员/闹钟变更统一走一条长连接，
        // 替代此前的多路轮询。自检循环负责建连与断线重连（5 秒内）；
        // 退出登录或切换宿舍时主动断开或重连
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(5000)
                val dormId = if (Backend.isRemote) repository.myDormId() else null
                val baseUrl = Backend.activeBaseUrl
                val token = Backend.sessionToken()
                // 确保 SSE 只在当前 App 处于活动/亮屏时进行重连，不至于后台费电
                if (dormId == null || token == null) {
                    sseJob?.cancel()
                    sseJob = null
                    sseDormId = null
                    continue
                }
                if (sseJob?.isActive == true) {
                    if (sseDormId != dormId) {
                        // 宿舍切换：重连到新宿舍的事件流
                        sseJob?.cancel()
                        sseJob = null
                    } else {
                        continue
                    }
                }
                sseDormId = dormId
                sseJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        SseClient.listen(baseUrl, token, dormId) { event, data ->
                            viewModelScope.launch {
                                handleSseEvent(event, data)
                            }
                        }
                    }
                }
            }
        }
    }
    // SSE 建立/重连后的状态收敛：补发未上报的确认、拉齐进行中的确认、
    // 补收断线/被杀期间发起且尚未结束的叫醒会话（15 分钟内的未完成会话）
    private suspend fun handleSseReconnect() {
        val dormId = repository.myDormId() ?: return
        // ① 补发上报失败的确认（弱网补传）
        // 增加网络重试延迟，防止服务器短时间拥堵，并强制执行一次缓存同步。
        runCatching { Backend.api.refreshCache() }
        if (repository.confirmNeedsResync() &&
            settings.value.phase == AlarmPhase.RINGING.name
        ) {
            val s = settings.value
            runCatching {
                Backend.api.postConfirmation(
                    dormId, s.round, todayString(), repository.ringingSessionStart()
                )
            }.onSuccess {
                repository.setConfirmResync(false)
            }
        }
        // ② 响铃进行中：拉齐断线期间漏掉的别端确认
        if (settings.value.phase == AlarmPhase.RINGING.name) {
            val r = Backend.api.fetchConfirmedUserIds(dormId, repository.ringingSessionStart())
            if (r is ApiResult.Ok && r.data.isNotEmpty()) {
                if (repository.mergeConfirmedUserIds(r.data)) {
                    AlarmScheduler.cancelReminder(getApplication())
                    getApplication<android.app.Application>().startService(
                        Intent(getApplication(), RingingService::class.java).apply {
                            action = RingingService.ACTION_STOP_CONFIRMED
                        }
                    )
                }
            }
            return
        }
        // ③ 不在响铃：检查未处理且未结束的叫醒会话（App 被杀时错过了响铃，或锁屏导致 SSE 断开）
        // 对于错过 15 分钟以上的 Ring 事件不予理会，视为历史。
        val ringResult = Backend.api.fetchLatestRing(dormId)
        if (ringResult !is ApiResult.Ok) return
        val ring = ringResult.data ?: return
        val tooOld = System.currentTimeMillis() - ring.triggeredAt > 15 * 60_000L
        if (ring.triggeredAt <= repository.lastRingHandled() || tooOld) return
        val confirms = Backend.api.fetchConfirmedUserIds(dormId, ring.triggeredAt)
        val confirmed = if (confirms is ApiResult.Ok) confirms.data else emptySet()
        val expected = repository.memberViews().map { it.id }.toSet()
        if (confirmed.size >= expected.size) {
            // 会话已全员确认结束：仅记录，不再拉响
            repository.setLastRingHandled(ring.triggeredAt)
            return
        }
        runCatching { handleRemoteRing(ring) }
    }
    // SSE 事件分发（viewModelScope 上执行）
    private suspend fun handleSseEvent(event: String, data: org.json.JSONObject) {
        when (event) {
            "hello" -> {
                // 连接/重连建立：状态收敛（补确认、拉响铃、补收被杀期间的会话）
                handleSseReconnect()
            }
            "ring_started" -> {
                val ringEvent = RingEvent(
                    round = data.optInt("round", 1),
                    date = data.optString("date", ""),
                    triggeredAt = data.optLong("triggeredAt", 0L)
                )
                val isNewer = ringEvent.triggeredAt > repository.lastRingHandled()
                val isFresh = ringEvent.triggeredAt >= System.currentTimeMillis() - 120_000
                if (isNewer && isFresh) {
                    runCatching { handleRemoteRing(ringEvent) }
                }
            }
            "confirmed" -> {
                val userId = data.optString("userId", "")
                val sessionId = data.optLong("sessionId", 0L)
                // 只认当前响铃会话的确认（会话号精确匹配，旧回合不泄漏）
                if (userId.isNotEmpty() &&
                    sessionId == repository.ringingSessionStart() &&
                    settings.value.phase == AlarmPhase.RINGING.name
                ) {
                    if (repository.mergeConfirmedUserIds(setOf(userId))) {
                        // 别端先凑齐全员：本机也要停铃
                        AlarmScheduler.cancelReminder(getApplication())
                        getApplication<android.app.Application>().startService(
                            Intent(getApplication(), RingingService::class.java).apply {
                                action = RingingService.ACTION_STOP_CONFIRMED
                            }
                        )
                    }
                }
            }
            "member_joined", "member_left" -> {
                runCatching { Backend.api.refreshCache() }
            }
            "alarms_changed" -> {
                // 闹钟配置变更：重拉并重注册（与回前台补注册同路径）
                rearmAllAlarms(getApplication())
            }
            else -> Unit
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
        repository.setLastRingHandled(event.triggeredAt)
        repository.updatePhaseToRinging()
        // 用服务端触发时刻对齐所有端的确认会话过滤窗口
        repository.markRingingSessionStart(event.triggeredAt)
        val context = getApplication<Application>()
        RingingService.startFromApp(context)
        AlarmScheduler.scheduleReminder(context)
        // 补拉断线期间可能漏掉的确认（按会话号精确匹配；全员则本机立即停铃）
        repository.myDormId()?.let { dormId ->
            val r = Backend.api.fetchConfirmedUserIds(dormId, event.triggeredAt)
            if (r is ApiResult.Ok && repository.mergeConfirmedUserIds(r.data)) {
                AlarmScheduler.cancelReminder(context)
                context.startService(Intent(context, RingingService::class.java).apply {
                    action = RingingService.ACTION_STOP_CONFIRMED
                })
            }
        }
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
            // 联机模式：通知别端拉铃（服务端 ring 事件，其他手机实时收到即本地响）。
            // 用服务端回执做两件事：① triggeredAt 记为已处理，防止自己的 SSE
            // 广播回流把刚解除的自己再拉响；② 作为响铃会话号写入会话起点，
            // 所有端（含发起端）用同一个号匹配合并确认
            if (Backend.isRemote) {
                repository.myDormId()?.let { dormId ->
                    runCatching {
                        // 每次测试发起唯一 demo 时间戳事件，确保服务端不作 30s 误抑制，其他设备能即时拉响新一轮
                        when (val r = Backend.api.postRing(dormId, 1, todayString(), "demo:${System.currentTimeMillis()}")) {
                            is ApiResult.Ok -> {
                                repository.setLastRingHandled(r.data.triggeredAt)
                                repository.markRingingSessionStart(r.data.triggeredAt)
                            }
                            is ApiResult.Err -> Unit
                        }
                    }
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
