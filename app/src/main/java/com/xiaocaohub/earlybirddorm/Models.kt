package com.xiaocaohub.earlybirddorm

data class DormMember(
    val id: Int,
    val name: String
)

data class MemberView(
    val id: String,
    val name: String,
    val isMe: Boolean
)

data class RingEvent(
    val round: Int,
    val date: String,
    val triggeredAt: Long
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

fun parseStringCsv(csv: String): Set<String> =
    csv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()

fun parseIntCsv(csv: String): Set<Int> =
    csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()

fun todayString(): String {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
    return fmt.format(java.util.Date())
}
