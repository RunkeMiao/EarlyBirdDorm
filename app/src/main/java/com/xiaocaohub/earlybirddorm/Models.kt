package com.xiaocaohub.earlybirddorm

data class DormMember(
    val id: Int,
    val name: String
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