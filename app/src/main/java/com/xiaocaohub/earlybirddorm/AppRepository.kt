package com.xiaocaohub.earlybirddorm

import android.content.Context
import android.content.Intent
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
        updateSettings { current ->
            current.copy(
                phase = AlarmPhase.RINGING.name,
                confirmedIdsCsv = "",
                round = 1,
                statusMessage = "第 1 轮响铃开始，请全员确认。"
            )
        }
    }

    // 一名成员确认清醒。返回 true 表示全员确认（调用方负责停铃/取消提醒）。
    // 主界面、全屏响铃页、通知栏动作共用此路径
    suspend fun confirmMember(id: Int): Boolean {
        val current = getSettings()
        if (current.phase != AlarmPhase.RINGING.name) return false

        val confirmed = parseIntCsv(current.confirmedIdsCsv)
        if (id in confirmed) return false

        val updated = confirmed + id
        val allConfirmed = updated.size == DemoMembers.size

        updateSettings {
            it.copy(
                confirmedIdsCsv = updated.sorted().joinToString(","),
                phase = if (allConfirmed) AlarmPhase.RESOLVED.name else it.phase,
                statusMessage = if (allConfirmed) {
                    "四名成员全部确认，闹钟已解除！"
                } else {
                    val name = DemoMembers.first { m -> m.id == id }.name
                    "$name 已确认，还差 ${DemoMembers.size - updated.size} 人。"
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
