package com.xiaocaohub.earlybirddorm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class NextDailyTriggerTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun hours(h: Long): Long = h * 3_600_000L

    private fun calendarOf(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Calendar = GregorianCalendar(utc).apply {
        clear()
        set(year, month, day, hour, minute, 0)
    }

    @Test
    fun `今天还没到点且今天在重复日内 - 触发今天`() {
        // 2026-10-27 是周二
        val now = calendarOf(2026, Calendar.OCTOBER, 27, 6, 0)

        val trigger = nextDailyTrigger(now, 7, 0, setOf(1, 2, 3, 4, 5))

        assertEquals(now.timeInMillis + hours(1), trigger)
    }

    @Test
    fun `今天已过点 - 触发下一个重复日`() {
        val now = calendarOf(2026, Calendar.OCTOBER, 27, 8, 0) // 周二 08:00

        val trigger = nextDailyTrigger(now, 7, 0, setOf(1, 2, 3, 4, 5))

        // 周三 07:00
        assertEquals(now.timeInMillis + hours(23), trigger)
    }

    @Test
    fun `下一天不在重复日内 - 跳到最近的一个匹配日`() {
        val now = calendarOf(2026, Calendar.OCTOBER, 28, 8, 0) // 周三 08:00

        // 只选周二(2)、周五(5)
        val trigger = nextDailyTrigger(now, 7, 0, setOf(2, 5))

        // 周五 07:00（周三 08:00 到周五 07:00 = 47 小时）
        assertEquals(now.timeInMillis + hours(47), trigger)
    }

    @Test
    fun `唯一的重复日已过 - 跨周回绕到下周同一天`() {
        val now = calendarOf(2026, Calendar.OCTOBER, 28, 8, 0) // 周三 08:00

        val trigger = nextDailyTrigger(now, 7, 0, setOf(3))

        // 下周三 07:00
        assertEquals(now.timeInMillis + hours(167), trigger)
    }

    @Test
    fun `触发时刻恰好等于当前时刻 - 必须跳到下周，不允许立刻重复触发`() {
        val now = calendarOf(2026, Calendar.OCTOBER, 28, 7, 0) // 周三 07:00 整

        val trigger = nextDailyTrigger(now, 7, 0, setOf(3))

        assertEquals(now.timeInMillis + hours(168), trigger)
    }

    @Test
    fun `重复日为空 - 返回 null`() {
        val now = calendarOf(2026, Calendar.OCTOBER, 27, 6, 0)

        assertNull(nextDailyTrigger(now, 7, 0, emptySet()))
    }
}
