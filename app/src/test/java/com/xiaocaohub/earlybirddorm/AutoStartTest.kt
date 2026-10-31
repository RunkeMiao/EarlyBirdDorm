package com.xiaocaohub.earlybirddorm

import org.junit.Assert.assertEquals
import org.junit.Test

// evaluateAutoStart 的完整行为表（详见 PermissionsScreen.kt 中的设计说明）
class AutoStartTest {

    @Test
    fun bootCount不可读_退化为纯自述() {
        val r = evaluateAutoStart(currentBoot = -1, handledBoot = 3, seenBoot = 3, selfConfirmed = true)
        assertEquals(true, r.satisfied)
        assertEquals(false, r.recordSeenBoot)
        assertEquals(false, r.clearSelfConfirmed)
    }

    @Test
    fun bootCount不可读_未自述_不满足() {
        val r = evaluateAutoStart(currentBoot = -1, handledBoot = -1, seenBoot = -1, selfConfirmed = false)
        assertEquals(false, r.satisfied)
        assertEquals(false, r.recordSeenBoot)
        assertEquals(false, r.clearSelfConfirmed)
    }

    @Test
    fun 本轮开机收到广播_直接验证通过() {
        val r = evaluateAutoStart(currentBoot = 56, handledBoot = 56, seenBoot = 55, selfConfirmed = false)
        assertEquals(true, r.satisfied)
        assertEquals(false, r.recordSeenBoot)
        assertEquals(false, r.clearSelfConfirmed)
    }

    @Test
    fun 首次安装_从未自述_首轮评估不满足() {
        // 安装发生在开机之后：handled=-1（装前那次 BOOT_COMPLETED 与本应用无关）
        val r = evaluateAutoStart(currentBoot = 56, handledBoot = -1, seenBoot = -1, selfConfirmed = false)
        assertEquals(false, r.satisfied)
        assertEquals(true, r.recordSeenBoot)
        assertEquals(true, r.clearSelfConfirmed)
    }

    @Test
    fun 新一轮开机未收到广播_撤销自述并重新索取() {
        // 用户自述过、上一轮验证过 seen=56；重启到 57 轮但 BootReceiver 没跑（自启动被关）
        val r = evaluateAutoStart(currentBoot = 57, handledBoot = -1, seenBoot = 56, selfConfirmed = true)
        assertEquals(false, r.satisfied)
        assertEquals(true, r.recordSeenBoot)
        assertEquals(true, r.clearSelfConfirmed)
    }

    @Test
    fun 同轮开机已评估过_自述作为逃生通道() {
        // 本轮开机判定失效后用户重新自述：不再重复撤销，放行待下轮验证
        val r = evaluateAutoStart(currentBoot = 57, handledBoot = -1, seenBoot = 57, selfConfirmed = true)
        assertEquals(true, r.satisfied)
        assertEquals(false, r.recordSeenBoot)
        assertEquals(false, r.clearSelfConfirmed)
    }

    @Test
    fun 自述后的下一次开机恢复正常_验证结果覆盖自述() {
        // 用户在上一轮欠着自述，重启后 BootReceiver 正常运行
        val r = evaluateAutoStart(currentBoot = 57, handledBoot = 57, seenBoot = 56, selfConfirmed = true)
        assertEquals(true, r.satisfied)
        assertEquals(false, r.recordSeenBoot)
        assertEquals(false, r.clearSelfConfirmed)
    }

    @Test
    fun 自述后持续失效_每轮开机都重新索取() {
        // 自述放行（seen=57）后重启到 58 轮仍未收到广播：再次撤销并索取
        val r = evaluateAutoStart(currentBoot = 58, handledBoot = -1, seenBoot = 57, selfConfirmed = true)
        assertEquals(false, r.satisfied)
        assertEquals(true, r.recordSeenBoot)
        assertEquals(true, r.clearSelfConfirmed)
    }
}
