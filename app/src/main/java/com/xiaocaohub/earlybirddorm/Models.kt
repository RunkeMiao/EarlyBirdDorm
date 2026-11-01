package com.xiaocaohub.earlybirddorm

data class DormMember(
    val id: Int,
    val name: String
)

// 确认流程的统一成员视图：真实宿舍成员（userId）或演示成员（"0".."3"）。
// simulated=true 表示演示模式（未入宿舍），UI 显示「模拟确认」按钮
data class MemberView(
    val id: String,
    val name: String,
    val isMe: Boolean,
    val simulated: Boolean
)

val DemoMembers = listOf(
    DormMember(0, "我"),
    DormMember(1, "蛋蛋"),
    DormMember(2, "转转"),
    DormMember(3, "苗苗")
)

enum class AlarmPhase {
    IDLE,
    RINGING,
    RESOLVED
}

enum class AppPage {
    HOME,
    ALARM,
    DORM
}

// 数据库里重复日期、已确认成员都以逗号分隔的数字串存储
fun parseIntCsv(csv: String): Set<Int> =
    csv.split(",")
        .mapNotNull { it.toIntOrNull() }
        .toSet()

// 已确认成员改存 userId（真实成员为 uuid；演示成员为 "0".."3"）。
// 列沿用 confirmedIdsCsv，存的是字符串 id
fun parseStringCsv(csv: String): Set<String> =
    csv.split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

// 确认事件按"哪一天的响铃轮"归并（联机同步用）
fun todayString(): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        .format(java.util.Date())

// 别端发起的叫醒事件（跨端拉铃）：triggeredAt 为服务端时间戳，
// 各端用同一时间戳对齐确认会话过滤
data class RingEvent(
    val round: Int,
    val date: String,
    val triggeredAt: Long
)