
package com.xiaocaohub.earlybirddorm

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// SSE 客户端（零依赖）：消费服务端 /api/dorms/:id/events 事件流，
// 叫醒/确认/成员/闹钟变更实时到达，替代多路轮询。
// 阻塞读流，需在 IO 线程调用；连接断开（对端关闭或 60 秒无心跳数据）
// 自然返回，由调用方的自检循环在 5 秒内重连。
object SseClient {

    fun listen(
        baseUrl: String,
        token: String,
        dormId: String,
        onEvent: (name: String, data: JSONObject) -> Unit
    ) {
        val conn = URL(baseUrl.trimEnd('/') + "/api/dorms/$dormId/events")
            .openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "text/event-stream")
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.connectTimeout = 10_000
        // 服务端每 25 秒发一次心跳（: ping）；60 秒收不到任何字节视为断线
        conn.readTimeout = 60_000
        conn.inputStream.bufferedReader().use { reader ->
            var eventName = "message"
            var dataLine: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                when {
                    line.startsWith(":") -> Unit // 心跳注释，忽略
                    line.startsWith("event:") -> eventName = line.substringAfter(":").trim()
                    line.startsWith("data:") -> dataLine = line.substringAfter(":").trim()
                    line.isBlank() -> {
                        // SSE 帧边界：派发上一组 event/data
                        dataLine?.let {
                            runCatching { onEvent(eventName, JSONObject(it)) }
                        }
                        eventName = "message"
                        dataLine = null
                    }
                    else -> Unit
                }
            }
        }
    }
}
