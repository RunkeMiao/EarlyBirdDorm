package com.xiaocaohub.earlybirddorm

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class AppRepository private constructor(private val context: Context) {

    private val database = AppDatabase.getInstance(context)
    private val dao = database.settingsDao()

    init {
        // 联机后端接入点初始化（按配置选择 RemoteApi / LocalApi）
        Backend.init(context, database)
    }
    
    val settingsFlow: Flow<AppSettingsEntity> = dao.getSettingsFlow().map { 
        it ?: AppSettingsEntity() 
    }

    suspend fun getSettings(): AppSettingsEntity {
        return withContext(Dispatchers.IO) {
            dao.getSettings() ?: AppSettingsEntity()
        }
    }

    // 返回更新后的实体：调用方（如闹钟注册）必须用数据库里的最新值，
    // 不能读界面 StateFlow——它在写入后可能尚未刷新
    suspend fun updateSettings(
        update: (AppSettingsEntity) -> AppSettingsEntity
    ): AppSettingsEntity {
        return withContext(Dispatchers.IO) {
            // 直接读 DAO，避免再包一层 withContext
            val current = dao.getSettings() ?: AppSettingsEntity()
            val updated = update(current)
            dao.save(updated)
            updated
        }
    }

    // 每日闹钟触发时调用：进入响铃状态，清空昨日确认记录，轮次重新从 1 计数
    suspend fun updatePhaseToRinging() {
        markRingingSessionStart()
        updateSettings { current ->
            current.copy(
                phase = AlarmPhase.RINGING.name,
                confirmedIdsCsv = "",
                round = 1,
                statusMessage = "第 1 轮响铃开始，请全员确认。"
            )
        }
    }

    // ============ 响铃会话标记（联机确认按会话过滤） ============

    // 记录本次响铃会话开始时刻：拉取别端确认时只认该时刻之后的记录，
    // 否则当天早前回合的确认会泄漏进新一回合（出现"没点就已确认"）
    fun markRingingSessionStart() {
        markRingingSessionStart(System.currentTimeMillis())
    }

    // 指定会话起点：跨端拉铃时用服务端触发时刻，保证各端过滤窗口一致
    fun markRingingSessionStart(at: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putLong(KEY_RINGING_SESSION_START, at)
        }
    }

    fun ringingSessionStart(): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_RINGING_SESSION_START, 0L)

    // ============ 连坐确认（成员身份 = userId；未入宿舍时为演示成员 "0".."3"） ============

    private fun sessionUserId(): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SESSION_USER_ID, null)

    suspend fun myDormId(): String? =
        sessionUserId()?.let { database.dormDao().findMyDorm(it)?.id }

    // 确认流程的成员集合：真实宿舍成员优先，未入宿舍回落演示成员
    suspend fun memberViews(): List<MemberView> {
        val meId = sessionUserId()
        val dorm = meId?.let { database.dormDao().findMyDorm(it) }
        if (dorm != null) {
            val members = database.dormDao().listMembers(dorm.id)
            if (members.isNotEmpty()) {
                return members.map {
                    MemberView(it.userId, it.nickname, it.userId == meId, simulated = false)
                }
            }
        }
        return DemoMembers.map {
            MemberView(it.id.toString(), it.name, it.id == 0, simulated = true)
        }
    }

    // 一名成员确认清醒。返回 true 表示全员确认（调用方负责停铃/取消提醒）。
    // 主界面、全屏响铃页、通知栏动作共用此路径
    suspend fun confirmMember(userId: String): Boolean {
        val members = memberViews()
        val expected = members.map { it.id }.toSet()
        val current = getSettings()
        if (current.phase != AlarmPhase.RINGING.name) return false

        val confirmed = parseStringCsv(current.confirmedIdsCsv)
        if (userId in confirmed) return false

        val updated = confirmed + userId
        val allConfirmed = expected.isNotEmpty() && expected.all { it in updated }

        updateSettings {
            it.copy(
                confirmedIdsCsv = updated.joinToString(","),
                phase = if (allConfirmed) AlarmPhase.RESOLVED.name else it.phase,
                statusMessage = if (allConfirmed) {
                    "全员确认，闹钟已解除！"
                } else {
                    val name = members.firstOrNull { m -> m.id == userId }?.name ?: "成员"
                    "$name 已确认，还差 ${(expected.size - updated.size).coerceAtLeast(0)} 人。"
                }
            )
        }

        // 联机模式：确认事件上报服务端（本地先行；上报失败置补发标记，
        // SSE 重连后由 MainViewModel 补发——弱网确认不再丢失）
        if (Backend.isRemote) {
            val dormId = myDormId()
            if (dormId != null) {
                val result = runCatching {
                    Backend.api.postConfirmation(
                        dormId, current.round, todayString(), ringingSessionStart()
                    )
                }.getOrElse { ApiResult.Err("network") }
                setConfirmResync(result is ApiResult.Err)
            }
        }
        return allConfirmed
    }

    /** 确认事件是否上报失败待补发（SSE 连接建立时由 MainViewModel 处理） */
    fun confirmNeedsResync(): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CONFIRM_NEEDS_RESYNC, false)

    fun setConfirmResync(needed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_CONFIRM_NEEDS_RESYNC, needed)
        }
    }

    // 最近处理过的叫醒事件时间戳（持久化：进程被杀重连后不重复拉响旧会话）
    fun lastRingHandled(): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_RING_HANDLED, 0L)

    fun setLastRingHandled(at: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putLong(KEY_LAST_RING_HANDLED, at)
        }
    }

    /**
     * 真实到点时上报叫醒事件：两台手机的本地闹钟几乎同时触发，
     * 服务端按 source（闹钟 id+时间）在 30 秒窗口内合并为同一事件，
     * 各端采用同一 triggeredAt 作为确认会话号——否则确认永不互通（各响各的）。
     */
    suspend fun postRingEventToServer(alarmId: Long, alarmTime: String) {
        if (!Backend.isRemote) return
        val dormId = myDormId() ?: return
        val round = getSettings().round
        val source = "alarm:$alarmId:$alarmTime"
        val result = runCatching {
            Backend.api.postRing(dormId, round, todayString(), source)
        }.getOrElse { return }
        if (result is ApiResult.Ok) {
            markRingingSessionStart(result.data.triggeredAt)
            setLastRingHandled(result.data.triggeredAt)
        }
    }

    // 合并别端确认的 userId 集合（联机拉取）。返回 true 表示合并后全员确认
    suspend fun mergeConfirmedUserIds(ids: Set<String>): Boolean {
        if (ids.isEmpty()) return false
        val members = memberViews()
        val expected = members.map { it.id }.toSet()
        val current = getSettings()
        if (current.phase != AlarmPhase.RINGING.name) return false

        val confirmed = parseStringCsv(current.confirmedIdsCsv)
        val updated = confirmed + ids
        if (updated == confirmed) return false

        val allConfirmed = expected.isNotEmpty() && expected.all { it in updated }
        updateSettings {
            it.copy(
                confirmedIdsCsv = updated.joinToString(","),
                phase = if (allConfirmed) AlarmPhase.RESOLVED.name else it.phase,
                statusMessage = if (allConfirmed) {
                    "全员确认，闹钟已解除！"
                } else {
                    "已确认 ${updated.size} 人，还差 ${(expected.size - updated.size).coerceAtLeast(0)} 人。"
                }
            )
        }
        return allConfirmed
    }

    // 重置状态
    suspend fun resetState() {
        updateSettings { current ->
            current.copy(
                phase = AlarmPhase.IDLE.name,
                confirmedIdsCsv = "",
                round = 0,
                statusMessage = "测试已重置。"
            )
        }
    }

    // ============ 闹钟（多闹钟） ============

    private val alarms = database.alarmDao()

    val alarmsFlow: Flow<List<AlarmEntity>> = alarms.alarmsFlow()

    suspend fun findAlarm(id: Long): AlarmEntity? = alarms.findById(id)

    suspend fun listEnabledAlarms(): List<AlarmEntity> = alarms.listEnabled()

    suspend fun listAllAlarms(): List<AlarmEntity> = alarms.list()

    // 闹钟跨端同步：ID 保留式合并（调用方负责先取消旧注册再重新注册）。
    // 相同「时间+重复日+备注」的行视为同一条闹钟：id 原地保留、只更新变化字段，
    // 避免整表删除重建导致列表 key 全变、UI 抽动重播动画
    suspend fun replaceAllAlarms(list: List<AlarmEntity>) {
        val remaining = alarms.list().toMutableList()
        val pendingInserts = mutableListOf<AlarmEntity>()

        for (remote in list) {
            val match = remaining.firstOrNull {
                it.time == remote.time &&
                    it.repeatDaysCsv == remote.repeatDaysCsv &&
                    it.label == remote.label
            }
            if (match != null) {
                remaining.remove(match)
                if (match.enabled != remote.enabled || match.isGroupAlarm != remote.isGroupAlarm) {
                    alarms.update(
                        id = match.id,
                        time = remote.time,
                        repeatDaysCsv = remote.repeatDaysCsv,
                        label = remote.label,
                        enabled = remote.enabled,
                        isGroupAlarm = remote.isGroupAlarm
                    )
                }
            } else {
                pendingInserts.add(remote)
            }
        }

        // 本地多出的（别端已删除/修改了身份）删除；新的插入
        remaining.forEach { alarms.delete(it.id) }
        pendingInserts.forEach { alarms.insert(it) }
    }

    suspend fun insertAlarm(alarm: AlarmEntity): Long = alarms.insert(alarm)

    suspend fun updateAlarm(
        id: Long,
        time: String,
        repeatDaysCsv: String,
        label: String,
        enabled: Boolean,
        isGroupAlarm: Boolean
    ) = alarms.update(id, time, repeatDaysCsv, label, enabled, isGroupAlarm)

    suspend fun setAlarmEnabled(id: Long, enabled: Boolean) =
        alarms.setEnabled(id, enabled)

    suspend fun deleteAlarm(id: Long) = alarms.delete(id)

    companion object {
        @Volatile
        private var INSTANCE: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
