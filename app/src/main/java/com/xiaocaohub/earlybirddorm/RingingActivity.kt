
package com.xiaocaohub.earlybirddorm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// 全屏响铃页：闹钟到点后拉起并覆盖锁屏（showWhenLocked + turnScreenOn），
// 提供「我已清醒 / 暂停本轮」大按钮。被系统后台启动限制拦截时静默失败，
// 通知栏操作仍然可用。状态实时订阅数据库，室友确认（含演示模拟）即时反映
class RingingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        setContent {
            RingingScreen(onDismiss = { finish() })
        }
    }
}

// 深色响铃配色：夜间叫醒不刺眼，与主界面暖橙强调色一致
private val RingingBg = Color(0xFF101A16)
private val RingingCard = Color(0xFF1B2823)
private val RingingAccent = Color(0xFFF47A4B)
private val RingingTextDim = Color(0xFF9BA8A2)

@Composable
private fun RingingScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var personalRinging by remember { mutableStateOf(RingingService.isPersonalRinging) }
    LaunchedEffect(Unit) {
        while (true) {
            personalRinging = RingingService.isPersonalRinging
            delay(250)
            if (!personalRinging) {
                onDismiss()
                break
            }
        }
    }
    if (personalRinging) {
        Column(
            modifier = Modifier.fillMaxSize().background(RingingBg).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Text("个人闹钟", color = RingingAccent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Text("起床啦，今天也要元气满满。", color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            BigRingingButton(text = "停止闹钟", filled = true, enabled = true) {
                RingingService.stopPersonalFromApp(context)
                onDismiss()
            }
        }
        return
    }
    val repository = remember { AppRepository.getInstance(context) }
    val settings by repository.settingsFlow.collectAsState(initial = AppSettingsEntity())

    // 服务侧暂停状态（通知栏「暂停本轮」后页面同步反映）
    var paused by remember {
        mutableStateOf(RingingService.isPausedByUser && !RingingService.isPlaying)
    }
    LaunchedEffect(Unit) {
        while (true) {
            paused = RingingService.isPausedByUser && !RingingService.isPlaying
            delay(500)
        }
    }

    val confirmed = remember(settings.confirmedIdsCsv) { parseStringCsv(settings.confirmedIdsCsv) }

    // 成员视图：真实宿舍成员优先，未入宿舍回落演示成员（每 2 秒刷新一次）
    val members by produceState(initialValue = emptyList<MemberView>()) {
        while (true) {
            value = repository.memberViews()
            kotlinx.coroutines.delay(2000)
        }
    }
    val selfId = members.firstOrNull { it.isMe }?.id
    val selfConfirmed = selfId != null && selfId in confirmed
    val matched = confirmed.count { id -> members.any { it.id == id } }
    val phase = remember(settings.phase) {
        runCatching { AlarmPhase.valueOf(settings.phase) }.getOrDefault(AlarmPhase.IDLE)
    }

    // 解除/结束后自动退场
    if (phase == AlarmPhase.RESOLVED || phase == AlarmPhase.IDLE) {
        LaunchedEffect(Unit) {
            delay(1200)
            onDismiss()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RingingBg)
            .padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(56.dp))
        Text(
            text = "早八连坐",
            color = RingingTextDim,
            fontSize = 13.sp,
            letterSpacing = 3.sp
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                phase == AlarmPhase.RESOLVED -> "闹钟已解除"
                phase == AlarmPhase.IDLE -> "闹钟已结束"
                paused -> "本轮已暂停"
                else -> "第 ${settings.round} 轮 · 响铃中"
            },
            color = RingingAccent,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = settings.statusMessage,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(26.dp))
        Text(
            text = "$matched / ${members.size}",
            color = Color.White,
            fontSize = 56.sp,
            fontWeight = FontWeight.Bold
        )
        Text(text = "全员起床确认", color = RingingTextDim, fontSize = 12.sp)
        Spacer(Modifier.height(30.dp))

        if (phase == AlarmPhase.RINGING) {
            BigRingingButton(
                text = if (selfConfirmed) "我已确认 · 等待室友" else "我已清醒并下床",
                filled = !selfConfirmed,
                enabled = !selfConfirmed && selfId != null
            ) {
                // 不带成员 id：服务解析为本人（真实 userId / 演示 "0"）
                RingingService.confirmMember(context, null)
            }
            Spacer(Modifier.height(12.dp))
            BigRingingButton(text = "暂停本轮", filled = false, enabled = !paused) {
                RingingService.stopFromApp(context)
                onDismiss()
            }
            Spacer(Modifier.height(26.dp))
            Text(text = "今天的室友", color = RingingTextDim, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                members.filter { !it.isMe }.forEach { member ->
                    val done = member.id in confirmed
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (done) Color(0xFF27402F) else RingingCard)
                            .clickable(enabled = !done) {
                                // 真实成员在各自手机确认（联机同步）；点按代确认用于单机测试
                                RingingService.confirmMember(context, member.id)
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (done) "${member.name} ✓" else "${member.name} 确认",
                            color = if (done) Color(0xFF8FCBA8) else Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else {
            BigRingingButton(text = "回到桌面", filled = true, enabled = true) { onDismiss() }
        }

        Spacer(Modifier.weight(1f))
        Text(
            text = "所有成员确认后闹钟才会解除；未全员确认时每分钟自动再响。",
            color = RingingTextDim,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 28.dp)
        )
    }
}

@Composable
private fun BigRingingButton(
    text: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    !enabled -> RingingCard
                    filled -> RingingAccent
                    else -> Color.Transparent
                }
            )
            .then(
                if (!filled && enabled) {
                    Modifier.border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> RingingTextDim
                filled -> Color(0xFF1A0F08)
                else -> Color.White
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
