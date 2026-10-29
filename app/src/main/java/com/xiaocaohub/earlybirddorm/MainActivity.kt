package com.xiaocaohub.earlybirddorm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.content.edit
import kotlinx.coroutines.launch

private val Paper: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF111714) else Color(0xFFF6F4EF)
private val CardSurface: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1B2420) else Color.White
private val Ink: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFE9EEE9) else Color(0xFF17231F)
private val Muted: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFA0AAA3) else Color(0xFF7C8580)
private val Accent: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFA27D) else Color(0xFFF47A4B)
private val AccentPale: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF482B20) else Color(0xFFFFE7DC)
private val Forest: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF203B32) else Color(0xFF183B32)
private val Green: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF8BC9A5) else Color(0xFF36795D)
private val AvatarTints = listOf(Color(0xFFFFE5D6), Color(0xFFDCEBE2), Color(0xFFE5E1F3), Color(0xFFDCE8F0))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
            android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        setContent { EarlyBirdTheme { EarlyBirdApp() } }
    }
}

@Composable
fun EarlyBirdTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFFFFA27D), onPrimary = Color(0xFF35180D), background = Color(0xFF111714),
        surface = Color(0xFF1B2420), onBackground = Color(0xFFE9EEE9), onSurface = Color(0xFFE9EEE9),
        onSurfaceVariant = Color(0xFFA0AAA3), primaryContainer = Color(0xFF482B20),
        onPrimaryContainer = Color(0xFFFFD9C9), secondary = Color(0xFF8BC9A5)
    ) else lightColorScheme(
        primary = Color(0xFFF47A4B), onPrimary = Color.White, background = Color(0xFFF6F4EF), surface = Color.White,
        onBackground = Color(0xFF17231F), onSurface = Color(0xFF17231F), onSurfaceVariant = Color(0xFF7C8580),
        primaryContainer = Color(0xFFFFE7DC), onPrimaryContainer = Color(0xFF17231F), secondary = Color(0xFF183B32)
    )
    MaterialTheme(colorScheme = scheme) { Surface(Modifier.fillMaxSize(), color = Paper) { content() } }
}

@Composable
private fun EarlyBirdApp() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("ebd_settings", Context.MODE_PRIVATE) }
    var permissionsGranted by remember { mutableStateOf(prefs.getBoolean("permission_setup_completed", false)) }
    if (!permissionsGranted) {
        PermissionPromptScreen(onAllPermissionsGranted = {
            prefs.edit { putBoolean("permission_setup_completed", true) }; permissionsGranted = true
        })
        return
    }
    val pagerState = rememberPagerState(pageCount = { AppPage.entries.size })
    val scope = rememberCoroutineScope()
    val viewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val settings by viewModel.settings.collectAsState()
    val confirmed = remember(settings.confirmedIdsCsv) { parseIntCsv(settings.confirmedIdsCsv) }
    val phase = remember(settings.phase) {
        runCatching { AlarmPhase.valueOf(settings.phase) }.getOrDefault(AlarmPhase.IDLE)
    }
    // 切页用缓出曲线，比默认弹簧更柔、更像系统导航
    val pageTransitionSpec = tween<Float>(durationMillis = 380, easing = FastOutSlowInEasing)
    val navigateTo: (AppPage) -> Unit = remember(scope, pagerState) {
        { page -> scope.launch { pagerState.animateScrollToPage(page.ordinal, animationSpec = pageTransitionSpec) } }
    }
    val onStart = remember(viewModel, context) { { viewModel.startSimulation(context) } }
    val onConfirmSelf = remember(viewModel, context) { { viewModel.confirmMember(0, context) } }
    val onReset = remember(viewModel, context) { { viewModel.resetSimulation(context) } }
    val onOpenAlarm = remember(scope, pagerState) { { navigateTo(AppPage.ALARM) } }
    val onAlarmTimeChange = remember(viewModel, context) { { time: String -> viewModel.updateAlarmTime(time, context) } }
    val onAlarmEnabledChange = remember(viewModel, context) { { enabled: Boolean -> viewModel.updateAlarmEnabled(enabled, context) } }
    val onRepeatChange = remember(viewModel, context) { { days: Set<Int> -> viewModel.updateRepeatDays(days, context) } }
    val onAlarmTest = remember(context) {
        { context.startActivity(Intent(context, AlarmTestActivity::class.java)) }
    }
    LaunchedEffect(phase, confirmed.size) {
        if (phase == AlarmPhase.RINGING && confirmed.size < DemoMembers.size) runCatching {
            RingingService.startFromApp(context); AlarmScheduler.scheduleReminder(context)
        }
    }
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        AppBottomBar(pagerState = pagerState, navigateTo = navigateTo)
    }) { pad ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { it },
            beyondViewportPageCount = 0,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                // 临界阻尼：落位不回弹，stiffness 降低后滑动收尾更从容
                snapAnimationSpec = spring(dampingRatio = 1f, stiffness = 160f)
            )
        ) { pageIndex ->
        when (AppPage.entries[pageIndex]) {
            AppPage.HOME -> HomePage(Modifier.padding(pad), settings.alarmTime, settings.alarmEnabled, DemoMembers,
                confirmed, phase, settings.round, settings.statusMessage,
                onStart, onConfirmSelf,
                { id -> viewModel.confirmMember(id, context) }, { }, onReset,
                onAlarmTest,
                onOpenAlarm)
            AppPage.ALARM -> AlarmPage(Modifier.padding(pad), settings.alarmTime, settings.alarmEnabled,
                remember(settings.repeatDaysCsv) { parseIntCsv(settings.repeatDaysCsv) },
                onAlarmTimeChange, onAlarmEnabledChange, onRepeatChange)
            AppPage.DORM -> DormPage(Modifier.padding(pad), DemoMembers)
        }
        }
    }
}

@Composable
private fun AppBottomBar(pagerState: PagerState, navigateTo: (AppPage) -> Unit) {
    // 只在页面停稳后更新选中项，避免左右滑动时整棵 UI 树跟着重组
    val currentPage by remember { derivedStateOf { pagerState.settledPage } }
    NavigationBar(containerColor = CardSurface, tonalElevation = 0.dp, modifier = Modifier.height(72.dp)) {
        listOf(AppPage.HOME to (Icons.Rounded.Home to "今天"), AppPage.ALARM to (Icons.Rounded.Alarm to "闹钟"), AppPage.DORM to (Icons.Rounded.Groups to "宿舍")).forEach { (page, pair) ->
            NavigationBarItem(selected = currentPage == page.ordinal, onClick = { navigateTo(page) },
                icon = { Icon(pair.first, contentDescription = pair.second) }, label = { Text(pair.second, fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent,
                    indicatorColor = AccentPale, unselectedIconColor = Muted, unselectedTextColor = Muted))
        }
    }
}

@Composable
private fun HomePage(modifier: Modifier, alarmTime: String, alarmEnabled: Boolean, members: List<DormMember>,
    confirmedIds: Set<Int>, phase: AlarmPhase, round: Int, statusMessage: String, onStart: () -> Unit,
    onConfirmSelf: () -> Unit, onSimulateConfirm: (Int) -> Unit, onTimeout: () -> Unit, onReset: () -> Unit,
    onAlarmTest: () -> Unit, onOpenAlarm: () -> Unit) {
    val progress = confirmedIds.size.toFloat() / members.size
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 28.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("CAMPUS · MORNING", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("早八，\n一起起。", color = Ink, fontSize = 31.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.size(50.dp).clip(CircleShape).background(CardSurface), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.LightMode, null, tint = Accent, modifier = Modifier.size(24.dp))
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Forest).padding(23.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(.12f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Alarm, null, tint = Color(0xFFFFB28D), modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text("宿舍晨间闹钟", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (alarmEnabled) "每天准时叫醒" else "闹钟暂未开启", color = Color.White.copy(.6f), fontSize = 11.sp)
                        }
                    }
                    LabelPill(when (phase) { AlarmPhase.IDLE -> "准备中"; AlarmPhase.RINGING -> "正在响铃"; AlarmPhase.RESOLVED -> "全员起床" }, phase == AlarmPhase.RESOLVED)
                }
                Row(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenAlarm).padding(vertical = 4.dp, horizontal = 2.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(alarmTime, color = Color.White, fontSize = 62.sp, lineHeight = 68.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
                    Text("AM", color = Color.White.copy(.55f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 11.dp))
                    Icon(Icons.Rounded.ArrowForward, contentDescription = "打开闹钟设置", tint = Color.White.copy(.55f), modifier = Modifier.padding(bottom = 13.dp).size(16.dp))
                }
                HorizontalDivider(color = Color.White.copy(.14f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("全员起床进度", color = Color.White.copy(.78f), fontSize = 13.sp)
                    Text("${confirmedIds.size} / ${members.size}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = Color(0xFFFFA47D), trackColor = Color.White.copy(.17f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onStart, enabled = phase != AlarmPhase.RINGING, modifier = Modifier.weight(1f).height(51.dp),
                        shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent, disabledContainerColor = Color.White.copy(.13f))) {
                        Icon(if (phase == AlarmPhase.RESOLVED) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp)); Text(when (phase) { AlarmPhase.IDLE -> "开始叫醒测试"; AlarmPhase.RINGING -> "响铃进行中"; AlarmPhase.RESOLVED -> "再来一轮" }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = onConfirmSelf, enabled = phase == AlarmPhase.RINGING && 0 !in confirmedIds,
                        modifier = Modifier.size(51.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(0.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(.24f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                        Icon(Icons.Rounded.Check, "我已起床")
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { Text("今天的室友", fontSize = 19.sp, fontWeight = FontWeight.Bold); Text("${confirmedIds.size} 人已确认 · ${members.size - confirmedIds.size} 人待起床", color = Muted, fontSize = 12.sp) }
                Text("${(progress * 100).toInt()}%", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        items(members, key = { it.id }) { member ->
            val isConfirmed = member.id in confirmedIds
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(CardSurface).padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(AvatarTints[member.id % AvatarTints.size]), contentAlignment = Alignment.Center) {
                    Text(member.name.take(1), color = Forest, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (member.id == 0) "我" else member.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(if (isConfirmed) "今天状态很棒" else if (phase == AlarmPhase.RINGING) "等待起床确认" else "准备迎接新一天", color = Muted, fontSize = 11.sp)
                }
                if (member.id != 0 && phase == AlarmPhase.RINGING && !isConfirmed) {
                    TextButton(onClick = { onSimulateConfirm(member.id) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("模拟确认", color = Accent, fontSize = 12.sp) }
                } else LabelPill(if (isConfirmed) "已起床" else "未确认", isConfirmed)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AccentPale).clickable(onClick = onAlarmTest).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Science, null, tint = Accent)
                Column(Modifier.weight(1f)) { Text("开发者测试", fontWeight = FontWeight.SemiBold, fontSize = 13.sp); Text("单机演示 · 室友状态尚未联网同步", color = Muted, fontSize = 11.sp) }
                Icon(Icons.Rounded.ArrowForward, null, tint = Accent, modifier = Modifier.size(18.dp))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = onReset, modifier = Modifier.weight(1f)) { Text("重置测试", color = Muted) }
                TextButton(onClick = onTimeout, enabled = phase == AlarmPhase.RINGING && confirmedIds.size < members.size, modifier = Modifier.weight(1f)) { Text("模拟超时", color = Muted) }
            }
            Text("连坐规则：所有成员确认后闹钟才会解除；未全员确认时，每分钟自动再响。", color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun AlarmPage(modifier: Modifier, alarmTime: String, alarmEnabled: Boolean, repeatDays: Set<Int>,
    onTimeChange: (String) -> Unit, onEnabledChange: (Boolean) -> Unit, onRepeatChange: (Set<Int>) -> Unit) {
    var hour by remember(alarmTime) { mutableIntStateOf(alarmTime.substringBefore(":").toIntOrNull() ?: 7) }
    var minute by remember(alarmTime) { mutableIntStateOf(alarmTime.substringAfter(":").toIntOrNull() ?: 0) }
    val labels = listOf("一", "二", "三", "四", "五", "六", "日")
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { PageHeading("闹钟", "给整个宿舍一个准时的早晨。") }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Forest).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("滚动选择起床时间", color = Color.White.copy(.68f), fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    TimeWheel(value = hour, range = 24, modifier = Modifier.weight(1f)) { hour = it; onTimeChange("%02d:%02d".format(it, minute)) }
                    Text(":", color = Color(0xFFFFB28D), fontSize = 42.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(bottom = 2.dp))
                    TimeWheel(value = minute, range = 60, modifier = Modifier.weight(1f)) { minute = it; onTimeChange("%02d:%02d".format(hour, it)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(42.dp)) {
                    Text("小时", color = Color.White.copy(.52f), fontSize = 11.sp)
                    Text("分钟", color = Color.White.copy(.52f), fontSize = 11.sp)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(CardSurface).padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text("启用宿舍闹钟", fontWeight = FontWeight.SemiBold); Text("到点后唤醒全宿舍", color = Muted, fontSize = 12.sp) }
                Switch(checked = alarmEnabled, onCheckedChange = onEnabledChange, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
            }
        }
        item { PageHeading("重复日期", "${repeatDays.size} 天 · 选择需要起床的日子") }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(CardSurface).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                labels.forEachIndexed { i, label ->
                    val day = i + 1; val selected = day in repeatDays
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (selected) Accent else Paper).clickable { onRepeatChange(if (selected) repeatDays - day else repeatDays + day) }.padding(vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("周$label", color = if (selected) Color.White else Muted, fontSize = 11.sp)
                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (selected) Color.White else Color.Transparent))
                    }
                }
            }
        }
        item { Text("系统会按所选时间和日期安排闹钟。Android 12 及以上需要允许「闹钟和提醒」权限。", color = Muted, fontSize = 12.sp, lineHeight = 18.sp) }
    }
}

/**
 * 时间滚轮：不再嵌套 LazyColumn。
 * 拖动时只在 graphicsLayer / 绘制阶段更新位移与缩放，数字文案在跨过整格时才重组，
 * 避免「每帧重组 + 字号重排」造成的掉帧。
 */
@Composable
private fun TimeWheel(value: Int, range: Int, modifier: Modifier = Modifier, onValueChange: (Int) -> Unit) {
    val itemHeightPx = with(LocalDensity.current) { 48.dp.toPx() }
    val scope = rememberCoroutineScope()
    val position = remember { Animatable(value.toFloat()) }
    val committed = remember { mutableIntStateOf(value) }
    val centerIndex by remember { derivedStateOf { position.value.roundToInt() } }

    LaunchedEffect(value) {
        if (value != committed.intValue) {
            committed.intValue = value
            position.snapTo(value.toFloat())
        }
    }

    val dragState = rememberDraggableState { delta ->
        val dy = delta
        scope.launch {
            position.stop()
            position.snapTo(position.value - dy / itemHeightPx)
        }
    }

    Box(
        modifier = modifier
            .height(180.dp)
            .clipToBounds()
            .draggable(
                orientation = Orientation.Vertical,
                state = dragState,
                onDragStopped = { velocity ->
                    val projected = position.value - (velocity / itemHeightPx) * 0.18f
                    val target = projected.roundToInt()
                    position.animateTo(target.toFloat(), spring(dampingRatio = 0.9f, stiffness = 400f))
                    val normalized = ((target % range) + range) % range
                    if (normalized != committed.intValue) {
                        committed.intValue = normalized
                        onValueChange(normalized)
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.fillMaxWidth(.72f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.12f)))
        for (slot in -3..3) {
            val itemIndex = centerIndex + slot
            val number = ((itemIndex % range) + range) % range
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .graphicsLayer {
                        val delta = itemIndex - position.value
                        translationY = delta * itemHeightPx
                        val progress = abs(delta).coerceIn(0f, 1f)
                        val scale = 1f - 0.26f * progress
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.55f * progress
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "%02d".format(number),
                    color = Color.White,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DormPage(modifier: Modifier, members: List<DormMember>) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { PageHeading("宿舍", "一起起床，开启新的一天。") }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Forest).padding(22.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Hotel, null, tint = Color(0xFFFFB28D), modifier = Modifier.size(25.dp))
                    LabelPill("${members.size} 位成员", true)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text("我的宿舍", color = Color.White.copy(.63f), fontSize = 12.sp); Text("早八小分队", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold) }
                HorizontalDivider(color = Color.White.copy(.14f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column { Text("成员", color = Color.White.copy(.6f), fontSize = 11.sp); Text("${members.size} / 4", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                    Column(horizontalAlignment = Alignment.End) { Text("邀请码", color = Color.White.copy(.6f), fontSize = 11.sp); Text("EARLY2026", color = Color(0xFFFFB28D), fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                }
            }
        }
        item { PageHeading("成员名单", "一起承担早起挑战。") }
        items(members, key = { it.id }) { member ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(CardSurface).padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(43.dp).clip(CircleShape).background(AvatarTints[member.id % AvatarTints.size]), contentAlignment = Alignment.Center) { Text(member.name.take(1), color = Forest, fontWeight = FontWeight.Bold) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(if (member.id == 0) "我" else member.name, fontWeight = FontWeight.SemiBold); Text(if (member.id == 0) "本机成员" else "宿舍成员", color = Muted, fontSize = 11.sp) }
                if (member.id == 0) LabelPill("你", true) else Icon(Icons.Rounded.Check, null, tint = Green, modifier = Modifier.size(19.dp))
            }
        }
        item { Text("当前邀请码仅用于界面展示，暂不支持其他设备加入。", color = Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Ink, fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun LabelPill(text: String, done: Boolean) {
    Box(Modifier.clip(CircleShape).background(if (done) Color(0xFFDCEBE2) else Color.White.copy(.14f)).padding(horizontal = 11.dp, vertical = 7.dp)) {
        Text(text, color = if (done) Green else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

