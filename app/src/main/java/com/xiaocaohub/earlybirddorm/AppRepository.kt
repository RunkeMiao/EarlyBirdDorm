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
