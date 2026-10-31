
package com.xiaocaohub.earlybirddorm

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.Flow

// 账号会话 + 宿舍归属。写操作走 Backend.api（接后端后自动切远程），
// 读操作直接订阅本地表（远程实现落地后由同步层写入同一套表）
class UserRepository private constructor(context: Context) {

    private val prefs =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val db = AppDatabase.getInstance(context)

    init {
        Backend.init(context, db)
    }

    private val users = db.userDao()
    private val dorms = db.dormDao()

    val currentUserId: String?
        get() = prefs.getString(KEY_SESSION_USER_ID, null)

    suspend fun currentUser(): UserEntity? =
        currentUserId?.let { users.findById(it) }

    suspend fun register(
        username: String,
        nickname: String,
        password: String
    ): ApiResult<UserEntity> = when (val result =
        Backend.api.register(username, nickname, password)) {
        is ApiResult.Ok -> {
            prefs.edit { putString(KEY_SESSION_USER_ID, result.data.id) }
            result
        }
        is ApiResult.Err -> result
    }

    suspend fun login(username: String, password: String): ApiResult<UserEntity> =
        when (val result = Backend.api.login(username, password)) {
            is ApiResult.Ok -> {
                prefs.edit { putString(KEY_SESSION_USER_ID, result.data.id) }
                result
            }
            is ApiResult.Err -> result
        }

    fun logout() {
        prefs.edit {
            remove(KEY_SESSION_USER_ID)
            remove(KEY_SESSION_TOKEN)
        }
    }

    fun myDormFlow(userId: String): Flow<DormEntity?> = dorms.myDormFlow(userId)

    fun membersFlow(dormId: String): Flow<List<DormMemberEntity>> =
        dorms.membersFlow(dormId)

    suspend fun createDorm(name: String): ApiResult<DormEntity> {
        val userId = currentUserId ?: return ApiResult.Err("请先登录")
        return Backend.api.createDorm(name, userId)
    }

    suspend fun joinDorm(inviteCode: String): ApiResult<DormEntity> {
        val userId = currentUserId ?: return ApiResult.Err("请先登录")
        return Backend.api.joinDorm(inviteCode, userId)
    }

    suspend fun leaveDorm(dormId: String): ApiResult<Unit> {
        val userId = currentUserId ?: return ApiResult.Err("请先登录")
        return Backend.api.leaveDorm(dormId, userId)
    }

    companion object {
        private const val KEY_SESSION_USER_ID = "session_user_id"

        @Volatile
        private var INSTANCE: UserRepository? = null

        fun getInstance(context: Context): UserRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: UserRepository(context.applicationContext)
                    .also { INSTANCE = it }
            }
        }
    }
}
