
package com.xiaocaohub.earlybirddorm

import java.security.MessageDigest
import java.util.UUID
import androidx.core.content.edit

// ============ 联机接口契约 ============
//
// 账号与宿舍的全部跨端语义都收敛在 Api 接口上。目前由 LocalApi 用本地 Room
// 实现（单机可完整走通注册/登录/建宿舍/凭码加入的全部流程与错误分支）；
// 接入后端后新增 RemoteApi（HTTP + WebSocket）实现同一接口并在 Backend.init
// 处切换，业务层与 UI 零改动。

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class Err(val message: String) : ApiResult<Nothing>()
}

interface Api {
    suspend fun register(
        username: String,
        nickname: String,
        password: String
    ): ApiResult<UserEntity>

    suspend fun login(username: String, password: String): ApiResult<UserEntity>

    suspend fun createDorm(name: String, ownerId: String): ApiResult<DormEntity>

    suspend fun joinDorm(inviteCode: String, userId: String): ApiResult<DormEntity>

    suspend fun leaveDorm(dormId: String, userId: String): ApiResult<Unit>

    // 连坐确认事件同步：本机确认上报、拉取别端确认集合。
    // sessionId = 响铃会话号（叫醒事件 triggeredAt），精确匹配防止
    // 上一轮确认泄漏进新一回合。单机模式为无操作；
    // 联机模式走服务端，本地先行、断线后可补发
    suspend fun postConfirmation(
        dormId: String,
        round: Int,
        date: String,
        sessionId: Long
    ): ApiResult<Unit>

    suspend fun fetchConfirmedUserIds(
        dormId: String,
        sessionId: Long
    ): ApiResult<Set<String>>

    // 闹钟配置跨端同步：整表推送/拉取（内容镜像，本地 id 不跨端）
    suspend fun pushAlarms(dormId: String, alarms: List<AlarmEntity>): ApiResult<Unit>

    suspend fun pullAlarms(dormId: String): ApiResult<List<AlarmEntity>>

    // 拉取「我的账号 + 宿舍 + 成员」并刷新本地缓存（联机模式周期/回前台调用，
    // 让别端加入宿舍等变更收敛到本机 UI）；单机模式为无操作
    suspend fun refreshCache(): ApiResult<Unit>

    // 叫醒事件（跨端拉铃）：一端发起、别端实时收到后本地拉响。
    // source 标识来源：真实闹钟传 "alarm:…:HH:mm"（服务端对同源 30 秒内
    // 合并，双机共享会话号）；演示传 null（每次开始都是新事件）
    suspend fun postRing(
        dormId: String,
        round: Int,
        date: String,
        source: String?
    ): ApiResult<RingEvent>

    suspend fun fetchLatestRing(dormId: String): ApiResult<RingEvent?>
}

// ============ 后端接入点 ============
//
// 联机配置存 SharedPreferences：开启后 Api 切换为 RemoteApi（HTTP 连服务端），
// 关闭则回落 LocalApi 单机模式。局域网测试把 DEFAULT_SERVER_URL 换成
// 运行 server/server.js 的电脑 IP；迁移 VPS 后改地址即可。

const val DEFAULT_SERVER_URL = "http://192.168.183.212:8787"
internal const val KEY_SYNC_ENABLED = "sync_enabled"
internal const val KEY_SYNC_BASE_URL = "sync_base_url"
internal const val KEY_SESSION_TOKEN = "session_token"
internal const val KEY_SESSION_USER_ID = "session_user_id"
internal const val KEY_RINGING_SESSION_START = "ringing_session_start"
internal const val KEY_CONFIRM_NEEDS_RESYNC = "confirm_needs_resync"
internal const val KEY_LAST_RING_HANDLED = "last_ring_handled"

object Backend {
    private lateinit var appContext: android.content.Context
    private lateinit var database: AppDatabase

    @Volatile
    lateinit var api: Api
        private set

    fun init(context: android.content.Context, db: AppDatabase) {
        if (!::appContext.isInitialized) {
            appContext = context.applicationContext
            database = db
        }
        if (!::api.isInitialized) {
            api = build()
        }
    }

    // 联机开关 / 服务器地址变更后调用
    fun rebuild() {
        if (::appContext.isInitialized) {
            api = build()
        }
    }

    val isRemote: Boolean
        get() = prefs().getBoolean(KEY_SYNC_ENABLED, false)

    var syncEnabled: Boolean
        get() = isRemote
        set(value) {
            prefs().edit { putBoolean(KEY_SYNC_ENABLED, value) }
        }

    var serverUrl: String
        get() = prefs().getString(KEY_SYNC_BASE_URL, DEFAULT_SERVER_URL)
            ?: DEFAULT_SERVER_URL
        set(value) {
            prefs().edit {
                putString(KEY_SYNC_BASE_URL, value.trim())
            }
        }

    // 当前生效的服务端地址（联机模式）；SSE 建连用
    val activeBaseUrl: String?
        get() = if (isRemote) serverUrl else null

    // 当前登录会话的 Bearer Token；SSE 建连用
    fun sessionToken(): String? = prefs().getString(KEY_SESSION_TOKEN, null)

    private fun prefs() =
        appContext.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)

    private fun build(): Api = if (isRemote) {
        RemoteApi(appContext, serverUrl)
    } else {
        LocalApi(database)
    }
}

// ============ 本地实现 ============

class LocalApi(private val db: AppDatabase) : Api {

    private val users get() = db.userDao()
    private val dorms get() = db.dormDao()

    override suspend fun register(
        username: String,
        nickname: String,
        password: String
    ): ApiResult<UserEntity> {
        val name = username.trim()
        if (name.length < 3 || name.length > 20) {
            return ApiResult.Err("用户名需 3-20 个字符")
        }
        if (nickname.isBlank()) {
            return ApiResult.Err("请填写昵称")
        }
        if (password.length < 6) {
            return ApiResult.Err("密码至少 6 位")
        }
        if (users.findByUsername(name) != null) {
            return ApiResult.Err("该用户名已被注册")
        }
        val user = UserEntity(
            id = UUID.randomUUID().toString(),
            username = name,
            nickname = nickname.trim(),
            passwordHash = hashPassword(name, password),
            createdAt = System.currentTimeMillis()
        )
        users.upsert(user)
        return ApiResult.Ok(user)
    }

    override suspend fun login(
        username: String,
        password: String
    ): ApiResult<UserEntity> {
        val name = username.trim()
        val user = users.findByUsername(name)
            ?: return ApiResult.Err("用户名或密码错误")
        if (user.passwordHash != hashPassword(name, password)) {
            return ApiResult.Err("用户名或密码错误")
        }
        return ApiResult.Ok(user)
    }

    override suspend fun createDorm(
        name: String,
        ownerId: String
    ): ApiResult<DormEntity> {
        if (name.isBlank()) {
            return ApiResult.Err("请填写宿舍名称")
        }
        val owner = users.findById(ownerId)
            ?: return ApiResult.Err("请先登录")

        // 邀请码碰撞概率极低，重复则换一个
        var code = generateInviteCode()
        while (dorms.findByInviteCode(code) != null) {
            code = generateInviteCode()
        }
        val dorm = DormEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            inviteCode = code,
            ownerId = ownerId,
            createdAt = System.currentTimeMillis()
        )
        dorms.insertDorm(dorm)
        dorms.insertMember(
            DormMemberEntity(
                dormId = dorm.id,
                userId = ownerId,
                nickname = owner.nickname,
                isOwner = true,
                joinedAt = System.currentTimeMillis()
            )
        )
        return ApiResult.Ok(dorm)
    }

    override suspend fun joinDorm(
        inviteCode: String,
        userId: String
    ): ApiResult<DormEntity> {
        val code = inviteCode.trim().uppercase()
        if (code.length != 6) {
            return ApiResult.Err("邀请码为 6 位字符")
        }
        val dorm = dorms.findByInviteCode(code)
            ?: return ApiResult.Err("邀请码无效或宿舍不存在")
        if (dorms.findMembership(dorm.id, userId) != null) {
            return ApiResult.Err("你已在该宿舍中")
        }
        val user = users.findById(userId)
            ?: return ApiResult.Err("请先登录")
        dorms.insertMember(
            DormMemberEntity(
                dormId = dorm.id,
                userId = userId,
                nickname = user.nickname,
                isOwner = false,
                joinedAt = System.currentTimeMillis()
            )
        )
        return ApiResult.Ok(dorm)
    }

    override suspend fun leaveDorm(dormId: String, userId: String): ApiResult<Unit> {
        val dorm = dorms.findById(dormId)
            ?: return ApiResult.Err("宿舍不存在")
        dorms.removeMember(dormId, userId)

        val rest = dorms.listMembers(dormId)
        if (rest.isEmpty()) {
            // 最后一人离开：宿舍解散
            dorms.deleteDorm(dormId)
        } else if (dorm.ownerId == userId) {
            // 房主退出：最早加入的成员接任房主
            val next = rest.minByOrNull { it.joinedAt }!!
            dorms.insertDorm(dorm.copy(ownerId = next.userId))
            dorms.insertMember(next.copy(isOwner = true))
        }
        return ApiResult.Ok(Unit)
    }

    // 单机模式无跨端同步
    override suspend fun postConfirmation(
        dormId: String,
        round: Int,
        date: String,
        sessionId: Long
    ): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun fetchConfirmedUserIds(
        dormId: String,
        sessionId: Long
    ): ApiResult<Set<String>> = ApiResult.Ok(emptySet())

    override suspend fun pushAlarms(
        dormId: String,
        alarms: List<AlarmEntity>
    ): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun pullAlarms(dormId: String): ApiResult<List<AlarmEntity>> =
        ApiResult.Ok(emptyList())

    override suspend fun refreshCache(): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun postRing(
        dormId: String,
        round: Int,
        date: String,
        source: String?
    ): ApiResult<RingEvent> =
        ApiResult.Ok(RingEvent(round, date, System.currentTimeMillis()))

    override suspend fun fetchLatestRing(dormId: String): ApiResult<RingEvent?> =
        ApiResult.Ok(null)
}

// ============ 工具 ============

// 本地演示鉴权用的口令摘要（接后端后删除，由服务端负责凭据校验）
internal fun hashPassword(username: String, password: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$username::$password".toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}

// 邀请码字符集去掉了易混淆的 0/O/1/I
internal fun generateInviteCode(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    return (1..6).map { chars.random() }.joinToString("")
}
