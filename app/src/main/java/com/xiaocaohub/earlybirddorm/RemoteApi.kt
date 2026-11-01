
package com.xiaocaohub.earlybirddorm

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// RemoteApi：Api 接口的 HTTP 实现（接后端）。
// REST 承载全部命令；成功结果回写本地表做缓存，UI 继续读 Room Flow 零改动。
// 实时推送（SSE）与确认事件同步在后续迭代接入。
class RemoteApi(
    private val context: Context,
    private val baseUrl: String
) : Api {

    private val db = AppDatabase.getInstance(context)
    private val prefs =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun token(): String? = prefs.getString(KEY_SESSION_TOKEN, null)

    // ============ HTTP 基础 ============

    // 必须切 IO 线程：Android 禁止主线程网络请求（NetworkOnMainThreadException）
    private suspend fun call(
        method: String,
        path: String,
        body: JSONObject? = null
    ): ApiResult<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val conn = URL(baseUrl.trimEnd('/') + path)
                .openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 5000
            conn.readTimeout = 8000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            token()?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            if (code in 200..299) {
                ApiResult.Ok(if (text.isBlank()) JSONObject() else JSONObject(text))
            } else {
                val message = runCatching { JSONObject(text).getString("error") }
                    .getOrDefault("服务器错误（$code）")
                ApiResult.Err(message)
            }
        } catch (e: Exception) {
            ApiResult.Err("无法连接服务器，请检查地址与网络")
        }
    }

    // ============ Api 实现 ============

    override suspend fun register(
        username: String,
        nickname: String,
        password: String
    ): ApiResult<UserEntity> {
        val name = username.trim()
        val hash = hashPassword(name, password)
        val payload = JSONObject()
            .put("username", name)
            .put("nickname", nickname.trim())
            .put("passwordHash", hash)
        return when (val r = call("POST", "/api/register", payload)) {
            is ApiResult.Ok -> {
                val user = userFrom(r.data.getJSONObject("user"), hash)
                prefs.edit { putString(KEY_SESSION_TOKEN, r.data.getString("token")) }
                db.userDao().upsert(user)
                pullMe()
                ApiResult.Ok(user)
            }
            is ApiResult.Err -> r
        }
    }

    override suspend fun login(
        username: String,
        password: String
    ): ApiResult<UserEntity> {
        val name = username.trim()
        val hash = hashPassword(name, password)
        val payload = JSONObject()
            .put("username", name)
            .put("passwordHash", hash)
        return when (val r = call("POST", "/api/login", payload)) {
            is ApiResult.Ok -> {
                val user = userFrom(r.data.getJSONObject("user"), hash)
                prefs.edit { putString(KEY_SESSION_TOKEN, r.data.getString("token")) }
                db.userDao().upsert(user)
                pullMe()
                ApiResult.Ok(user)
            }
            is ApiResult.Err -> r
        }
    }

    override suspend fun createDorm(
        name: String,
        ownerId: String
    ): ApiResult<DormEntity> {
        return when (val r = call("POST", "/api/dorms", JSONObject().put("name", name.trim()))) {
            is ApiResult.Ok -> {
                val dorm = dormFrom(r.data.getJSONObject("dorm"))
                // dorms 表也要写：UI 的宿舍卡是 dorms JOIN members 查询，缺行则永远显示创建卡片
                db.dormDao().insertDorm(dorm)
                cacheMembers(dorm.id, r.data.getJSONArray("members"))
                ApiResult.Ok(dorm)
            }
            is ApiResult.Err -> r
        }
    }

    override suspend fun joinDorm(
        inviteCode: String,
        userId: String
    ): ApiResult<DormEntity> {
        val payload = JSONObject().put("inviteCode", inviteCode.trim().uppercase())
        return when (val r = call("POST", "/api/dorms/join", payload)) {
            is ApiResult.Ok -> {
                val dorm = dormFrom(r.data.getJSONObject("dorm"))
                db.dormDao().insertDorm(dorm)
                cacheMembers(dorm.id, r.data.getJSONArray("members"))
                ApiResult.Ok(dorm)
            }
            is ApiResult.Err -> r
        }
    }

    override suspend fun leaveDorm(dormId: String, userId: String): ApiResult<Unit> {
        return when (val r = call("POST", "/api/dorms/leave")) {
            is ApiResult.Ok -> {
                db.dormDao().removeAllMembers(dormId)
                db.dormDao().deleteDorm(dormId)
                ApiResult.Ok(Unit)
            }
            is ApiResult.Err -> r
        }
    }

    // ============ 确认事件同步 ============

    override suspend fun postConfirmation(
        dormId: String,
        round: Int,
        date: String,
        sessionId: Long
    ): ApiResult<Unit> {
        val payload = JSONObject()
            .put("round", round)
            .put("date", date)
            .put("sessionId", sessionId)
        return when (val r = call("POST", "/api/dorms/$dormId/confirmations", payload)) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> r
        }
    }

    override suspend fun fetchConfirmedUserIds(
        dormId: String,
        sessionId: Long
    ): ApiResult<Set<String>> {
        return when (val r = call("GET", "/api/dorms/$dormId/confirmations")) {
            is ApiResult.Ok -> {
                val arr = r.data.optJSONArray("confirmations")
                val ids = mutableSetOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        // 只认本响铃会话的确认（精确相等，无时间窗，
                        // 上一轮的确认不可能泄漏进新一回合）
                        if (item.optLong("sessionId", 0L) == sessionId) {
                            ids.add(item.getString("userId"))
                        }
                    }
                }
                ApiResult.Ok(ids)
            }
            is ApiResult.Err -> r
        }
    }

    // ============ 闹钟配置同步 ============

    override suspend fun pushAlarms(
        dormId: String,
        alarms: List<AlarmEntity>
    ): ApiResult<Unit> {
        val arr = org.json.JSONArray()
        alarms.forEach { a ->
            arr.put(
                JSONObject()
                    .put("time", a.time)
                    .put("repeatDaysCsv", a.repeatDaysCsv)
                    .put("enabled", a.enabled)
                    .put("label", a.label)
                    .put("isGroupAlarm", a.isGroupAlarm)
            )
        }
        val payload = JSONObject().put("alarms", arr)
        return when (val r = call("POST", "/api/dorms/$dormId/alarms", payload)) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> r
        }
    }

    override suspend fun pullAlarms(dormId: String): ApiResult<List<AlarmEntity>> {
        return when (val r = call("GET", "/api/dorms/$dormId/alarms")) {
            is ApiResult.Ok -> {
                val arr = r.data.optJSONArray("alarms")
                val list = mutableListOf<AlarmEntity>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        list.add(
                            AlarmEntity(
                                time = o.optString("time", "07:00"),
                                repeatDaysCsv = o.optString("repeatDaysCsv", "1,2,3,4,5"),
                                enabled = o.optBoolean("enabled", true),
                                label = o.optString("label", ""),
                                isGroupAlarm = o.optBoolean("isGroupAlarm", true)
                            )
                        )
                    }
                }
                ApiResult.Ok(list)
            }
            is ApiResult.Err -> r
        }
    }

    // ============ 缓存回写 ============

    // 拉取「我的账号 + 我的宿舍」并回写本地表，
    // 让既有 UI（读 Room Flow）在联机模式下照常工作
    override suspend fun refreshCache(): ApiResult<Unit> {
        pullMe()
        return ApiResult.Ok(Unit)
    }

    // ============ 叫醒事件（跨端拉铃） ============

    override suspend fun postRing(
        dormId: String,
        round: Int,
        date: String,
        source: String?
    ): ApiResult<RingEvent> {
        val payload = JSONObject().put("round", round).put("date", date)
        source?.let { payload.put("source", it) }
        return when (val r = call("POST", "/api/dorms/$dormId/ring", payload)) {
            is ApiResult.Ok -> ApiResult.Ok(
                RingEvent(
                    round = r.data.optInt("round", round),
                    date = r.data.optString("date", date),
                    // 用服务端触发时刻：发起端据此把自己的事件标记为已处理，
                    // 避免「确认后又被自己的事件重新拉响」
                    triggeredAt = r.data.optLong("triggeredAt", System.currentTimeMillis())
                )
            )
            is ApiResult.Err -> r
        }
    }

    override suspend fun fetchLatestRing(dormId: String): ApiResult<RingEvent?> {
        return when (val r = call("GET", "/api/dorms/$dormId/ring")) {
            is ApiResult.Ok -> {
                val event = r.data.optJSONObject("event")
                ApiResult.Ok(
                    if (event != null) {
                        RingEvent(
                            round = event.optInt("round", 1),
                            date = event.optString("date", ""),
                            triggeredAt = event.optLong("triggeredAt", 0L)
                        )
                    } else {
                        null
                    }
                )
            }
            is ApiResult.Err -> r
        }
    }

    suspend fun pullMe() {
        when (val r = call("GET", "/api/me")) {
            is ApiResult.Ok -> {
                if (r.data.has("user")) {
                    db.userDao().upsert(userFrom(r.data.getJSONObject("user"), ""))
                }
                val dormJson = r.data.optJSONObject("dorm")
                if (dormJson != null) {
                    val dorm = dormFrom(dormJson)
                    db.dormDao().insertDorm(dorm)
                    cacheMembers(dorm.id, r.data.getJSONArray("members"))
                }
            }
            is ApiResult.Err -> Unit
        }
    }

    private suspend fun cacheMembers(dormId: String, arr: org.json.JSONArray) {
        val dao = db.dormDao()
        dao.removeAllMembers(dormId)
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            dao.insertMember(
                DormMemberEntity(
                    dormId = dormId,
                    userId = m.getString("userId"),
                    nickname = m.optString("nickname", ""),
                    isOwner = m.optBoolean("isOwner", false),
                    joinedAt = m.optLong("joinedAt", 0L)
                )
            )
        }
    }

    private fun userFrom(o: JSONObject, passwordHash: String) = UserEntity(
        id = o.getString("id"),
        username = o.getString("username"),
        nickname = o.optString("nickname", ""),
        passwordHash = passwordHash,
        createdAt = o.optLong("createdAt", 0L)
    )

    private fun dormFrom(o: JSONObject) = DormEntity(
        id = o.getString("id"),
        name = o.optString("name", ""),
        inviteCode = o.optString("inviteCode", ""),
        ownerId = o.optString("ownerId", ""),
        createdAt = o.optLong("createdAt", 0L)
    )

    companion object {
        // 连通性探测（联机开关用）
        fun ping(baseUrl: String): Boolean = try {
            val conn = URL(baseUrl.trimEnd('/') + "/api/health")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            val ok = conn.responseCode in 200..299
            conn.disconnect()
            ok
        } catch (e: Exception) {
            false
        }
    }
}
