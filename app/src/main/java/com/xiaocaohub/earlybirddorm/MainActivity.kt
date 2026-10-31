package com.xiaocaohub.earlybirddorm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.content.edit
import kotlinx.coroutines.launch

// 主题色只在深浅色切换时换一次，避免每个 @Composable get() 都订阅 isSystemInDarkTheme
@Immutable
private class AppPalette(
    val paper: Color,
    val cardSurface: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val accentPale: Color,
    val forest: Color,
    val green: Color
)

private val LightPalette = AppPalette(
    paper = Color(0xFFF6F4EF),
    cardSurface = Color.White,
    ink = Color(0xFF17231F),
    muted = Color(0xFF7C8580),
    accent = Color(0xFFF47A4B),
    accentPale = Color(0xFFFFE7DC),
    forest = Color(0xFF183B32),
    green = Color(0xFF36795D)
)

private val DarkPalette = AppPalette(
    paper = Color(0xFF111714),
    cardSurface = Color(0xFF1B2420),
    ink = Color(0xFFE9EEE9),
    muted = Color(0xFFA0AAA3),
    accent = Color(0xFFFFA27D),
    accentPale = Color(0xFF482B20),
    forest = Color(0xFF203B32),
    green = Color(0xFF8BC9A5)
)

private val LocalAppPalette = staticCompositionLocalOf { LightPalette }

private val Paper: Color @Composable get() = LocalAppPalette.current.paper
private val CardSurface: Color @Composable get() = LocalAppPalette.current.cardSurface
private val Ink: Color @Composable get() = LocalAppPalette.current.ink
private val Muted: Color @Composable get() = LocalAppPalette.current.muted
private val Accent: Color @Composable get() = LocalAppPalette.current.accent
private val AccentPale: Color @Composable get() = LocalAppPalette.current.accentPale
private val Forest: Color @Composable get() = LocalAppPalette.current.forest
private val Green: Color @Composable get() = LocalAppPalette.current.green
private val AvatarTints = listOf(Color(0xFFFFE5D6), Color(0xFFDCEBE2), Color(0xFFE5E1F3), Color(0xFFDCE8F0))

// 形状只建一次，列表滚动时不再反复 new
private val HeaderIconShape = RoundedCornerShape(13.dp)
private val ForestCardShape = RoundedCornerShape(30.dp)
private val AlarmCardShape = RoundedCornerShape(28.dp)
private val RowCardShape = RoundedCornerShape(21.dp)
private val DemoCardShape = RoundedCornerShape(20.dp)
private val ButtonShape = RoundedCornerShape(16.dp)
private val DayCellShape = RoundedCornerShape(14.dp)
private val WheelHighlightShape = RoundedCornerShape(14.dp)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // 系统原生启动遮罩：初始化（权限门槛 + Room 首包）期间显示应用图标，
        // 内容就绪后由 onInitialized 置位揭幕，避免空白窗与默认值闪现
        val splashScreen = installSplashScreen()
        var initialized by mutableStateOf(false)
        splashScreen.setKeepOnScreenCondition { !initialized }
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        }
        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        requestHighRefreshRate()
        setContent { EarlyBirdTheme { EarlyBirdApp(onInitialized = { initialized = true }) } }
    }

    // 声明要用设备最高刷新率（120Hz）：系统帧率分档默认 normal=60，
    // 不声明的 App 会被压到 60fps 档，120Hz 屏白搭
    private fun requestHighRefreshRate() {
        val display = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val bestMode = display.supportedModes
            .filter { it.refreshRate >= 119f }
            .maxByOrNull { it.refreshRate }
            ?: return

        window.attributes = window.attributes.apply {
            preferredDisplayModeId = bestMode.modeId
            // 兼容部分厂商 ROM：modeId 之外再按频率请求一次
            preferredRefreshRate = bestMode.refreshRate
        }
    }
}

@Composable
fun EarlyBirdTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val palette = if (dark) DarkPalette else LightPalette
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
    // 状态栏/导航栏图标要跟背景反色，否则浅色纸底 + 白色状态栏文字看不清
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalAppPalette provides palette) {
        MaterialTheme(colorScheme = scheme) {
            Surface(Modifier.fillMaxSize(), color = palette.paper) { content() }
        }
    }
}

@Composable
private fun EarlyBirdApp(onInitialized: () -> Unit) {
    val context = LocalContext.current
    val viewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val settingsLoaded by viewModel.settingsLoaded.collectAsState()

    // 权限门槛异步化：SharedPreferences 首次加载与 4 项系统服务检查移出首帧，
    // 与 Room 首包数据并行就绪，期间由系统启动遮罩覆盖
    var permissionsGranted by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        permissionsGranted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getBoolean(KEY_PERMISSION_SETUP_COMPLETED, false) &&
                hasAllAlarmPrerequisites(context)
        }
    }

    val gate = permissionsGranted
    if (gate == null) return  // 启动遮罩仍在，等待门槛结果

    // SharedPreferences 已在 IO 线程加载过，此处为进程缓存命中，无磁盘 IO
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    // 揭幕时机：权限页不依赖 Room；主界面必须等 Room 就绪（防默认值闪现）
    LaunchedEffect(gate, settingsLoaded) {
        if (!gate || settingsLoaded) onInitialized()
    }

    if (!gate) {
        PermissionPromptScreen(onAllPermissionsGranted = {
            prefs.edit { putBoolean(KEY_PERMISSION_SETUP_COMPLETED, true) }; permissionsGranted = true
        })
        return
    }
    val pagerState = rememberPagerState(pageCount = { AppPage.entries.size })
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsState()
    if (!settingsLoaded) {
        // 兜底分支：正常情况下遮罩揭幕时 Room 已就绪，用户看不到这里
        Box(Modifier.fillMaxSize())
        return
    }
    val confirmed = remember(settings.confirmedIdsCsv) { parseIntCsv(settings.confirmedIdsCsv) }
    val phase = remember(settings.phase) {
        runCatching { AlarmPhase.valueOf(settings.phase) }.getOrDefault(AlarmPhase.IDLE)
    }
    val pageTransitionSpec = remember { tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing) }
    val navigateTo: (AppPage) -> Unit = remember(scope, pagerState) {
        { page -> scope.launch { pagerState.animateScrollToPage(page.ordinal, animationSpec = pageTransitionSpec) } }
    }
    val onStart = remember(viewModel, context) { { viewModel.startSimulation(context) } }
    val onConfirmSelf = remember(viewModel, context) { { viewModel.confirmMember(0, context) } }
    val onReset = remember(viewModel, context) { { viewModel.resetSimulation(context) } }
    val onOpenAlarm = remember(navigateTo) { { navigateTo(AppPage.ALARM) } }
    val onSimulateConfirm = remember(viewModel, context) { { id: Int -> viewModel.confirmMember(id, context) } }
    val onAlarmTimeChange = remember(viewModel, context) { { time: String -> viewModel.updateAlarmTime(time, context) } }
    val onAlarmEnabledChange = remember(viewModel, context) {
        { enabled: Boolean ->
            viewModel.updateAlarmEnabled(enabled, context)
            if (enabled && !AlarmScheduler.canScheduleExact(context)) {
                AlarmScheduler.openExactAlarmSettings(context)
                android.widget.Toast.makeText(
                    context,
                    "请先允许「闹钟和提醒」权限，否则闹钟不会按时响",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    val onRepeatChange = remember(viewModel, context) { { days: Set<Int> -> viewModel.updateRepeatDays(days, context) } }
    val onAlarmTest = remember(context) {
        { context.startActivity(Intent(context, AlarmTestActivity::class.java)) }
    }
    var exactAlarmGranted by remember { mutableStateOf(AlarmScheduler.canScheduleExact(context)) }
    var notificationGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                exactAlarmGranted = AlarmScheduler.canScheduleExact(context)
                notificationGranted = hasNotificationPermission(context)
                val batteryGranted = isIgnoringBatteryOptimizations(context)
                val autoStartSatisfied = isAutoStartSatisfied(context)
                android.util.Log.i(
                    "EarlyBirdAlarm",
                    "回前台权限检查：精确闹钟=$exactAlarmGranted 通知=$notificationGranted " +
                        "电池白名单=$batteryGranted 自启动=$autoStartSatisfied"
                )
                if (!exactAlarmGranted || !notificationGranted || !batteryGranted || !autoStartSatisfied) {
                    // 权限被关闭或自启动链路失效（重启后 BootReceiver 未运行）：
                    // 撤销完成标记并强制回到权限引导页重新索取
                    prefs.edit { putBoolean(KEY_PERMISSION_SETUP_COMPLETED, false) }
                    permissionsGranted = false
                    return@LifecycleEventObserver
                }
                // 回前台补注册一次闹钟（授权后返回、被系统清理等场景）。
                // 注意必须由数据库直读后注册：冷启动首帧 StateFlow 还是
                // initialValue（默认值），用它注册会覆盖用户真实设置
                viewModel.rearmDailyAlarm(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(phase, confirmed.size) {
        if (phase == AlarmPhase.RINGING && confirmed.size < DemoMembers.size &&
            !RingingService.isPlaying && !RingingService.isPausedByUser
        ) {
            runCatching {
                RingingService.startFromApp(context)
                AlarmScheduler.scheduleReminder(context)
            }
        }
    }
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        AppBottomBar(pagerState = pagerState, navigateTo = navigateTo)
    }) { pad ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { it },
            // 全部预组合：只有 3 页，保留相邻 1 页时首次切到"宿舍"仍会现场组合掉帧；
            // 3 页内存开销可忽略，换来每次切换都是现成的
            beyondViewportPageCount = AppPage.entries.size,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapAnimationSpec = spring(dampingRatio = 1f, stiffness = 160f)
            )
        ) { pageIndex ->
            when (AppPage.entries[pageIndex]) {
                AppPage.HOME -> HomePage(
                    Modifier.padding(pad), settings.alarmTime, settings.alarmEnabled, DemoMembers,
                    confirmed, phase, settings.round, settings.statusMessage,
                    onStart, onConfirmSelf, onSimulateConfirm, onReset, onAlarmTest, onOpenAlarm
                )
                AppPage.ALARM -> AlarmPage(
                    Modifier.padding(pad), settings.alarmTime, settings.alarmEnabled,
                    remember(settings.repeatDaysCsv) { parseIntCsv(settings.repeatDaysCsv) },
                    exactAlarmGranted = exactAlarmGranted,
                    notificationGranted = notificationGranted,
                    onOpenExactAlarmSettings = { AlarmScheduler.openExactAlarmSettings(context) },
                    onTimeChange = onAlarmTimeChange,
                    onEnabledChange = onAlarmEnabledChange,
                    onRepeatChange = onRepeatChange
                )
                AppPage.DORM -> DormPage(Modifier.padding(pad), DemoMembers)
            }
        }
    }
}

@Composable
private fun AppBottomBar(pagerState: PagerState, navigateTo: (AppPage) -> Unit) {
    // 跟随手指实时移动：currentPage 过半屏即切换，offsetFraction 是页间连续小数，
    // 两者相加得到 0..2 的连续位置——拖到哪高亮到哪，不再等页面停稳
    val indicatorPos by remember {
        derivedStateOf { pagerState.currentPage + pagerState.currentPageOffsetFraction }
    }
    val selectedPage by remember { derivedStateOf { pagerState.currentPage } }
    val items = listOf(
        AppPage.HOME to (Icons.Rounded.Home to "今天"),
        AppPage.ALARM to (Icons.Rounded.Alarm to "闹钟"),
        AppPage.DORM to (Icons.Rounded.Groups to "宿舍")
    )

    BoxWithConstraints(
        Modifier.fillMaxWidth().height(76.dp).background(CardSurface)
    ) {
        val pageCount = items.size
        val slotWidth = maxWidth / pageCount
        val gestureInset = 10.dp
        val pillWidth = 64.dp
        val pillHeight = 32.dp
        val pillShape = RoundedCornerShape(16.dp)

        Box(Modifier.fillMaxSize().padding(bottom = gestureInset)) {
            // 滑动高亮胶囊：只包图标，随手指连续移动
            Box(
                Modifier
                    .offset {
                        val slotPx = slotWidth.toPx()
                        val pillPx = pillWidth.toPx()
                        IntOffset(
                            x = (slotPx * indicatorPos + (slotPx - pillPx) / 2f).roundToInt(),
                            y = 4.dp.roundToPx()
                        )
                    }
                    .size(pillWidth, pillHeight)
                    .background(AccentPale, pillShape)
            )

            // 三个格子：图标对齐胶囊带，文字在外；点击区是整个格子
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, (page, pair) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top,
                        modifier = Modifier
                            .width(slotWidth)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                // 不要涟漪：与滑动高亮叠在一起显得杂乱
                                indication = null
                            ) { navigateTo(page) }
                            .padding(top = 4.dp),
                    ) {
                        // 图标盒与胶囊同高，保证图标落在胶囊正中
                        Box(
                            Modifier.size(pillWidth, pillHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                pair.first,
                                contentDescription = pair.second,
                                tint = if (index == selectedPage) Accent else Muted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            pair.second,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (index == selectedPage) Accent else Muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePage(
    modifier: Modifier, alarmTime: String, alarmEnabled: Boolean, members: List<DormMember>,
    confirmedIds: Set<Int>, phase: AlarmPhase, round: Int, statusMessage: String, onStart: () -> Unit,
    onConfirmSelf: () -> Unit, onSimulateConfirm: (Int) -> Unit, onReset: () -> Unit,
    onAlarmTest: () -> Unit, onOpenAlarm: () -> Unit
) {
    val progress = confirmedIds.size.toFloat() / members.size
    val hour = alarmTime.substringBefore(":").toIntOrNull() ?: 7
    val amPm = if (hour < 12) "AM" else "PM"
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 28.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(contentType = "header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("CAMPUS · MORNING", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("早八，\n一起起。", color = Ink, fontSize = 31.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.size(50.dp).background(CardSurface, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.LightMode, null, tint = Accent, modifier = Modifier.size(24.dp))
                }
            }
        }
        item(contentType = "alarmCard") {
            Column(
                Modifier.fillMaxWidth().background(Forest, ForestCardShape).padding(23.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(38.dp).background(Color.White.copy(.12f), HeaderIconShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Alarm, null, tint = Color(0xFFFFB28D), modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text("宿舍晨间闹钟", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (alarmEnabled) "每天准时叫醒" else "闹钟暂未开启", color = Color.White.copy(.6f), fontSize = 11.sp)
                        }
                    }
                    LabelPill(when (phase) { AlarmPhase.IDLE -> "准备中"; AlarmPhase.RINGING -> "正在响铃"; AlarmPhase.RESOLVED -> "全员起床" }, phase == AlarmPhase.RESOLVED)
                }
                Row(
                    Modifier.clip(DayCellShape).clickable(onClick = onOpenAlarm).padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(alarmTime, color = Color.White, fontSize = 62.sp, lineHeight = 68.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
                    Text(amPm, color = Color.White.copy(.55f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 11.dp))
                    Icon(Icons.Rounded.ArrowForward, contentDescription = "打开闹钟设置", tint = Color.White.copy(.55f), modifier = Modifier.padding(bottom = 13.dp).size(16.dp))
                }
                HorizontalDivider(color = Color.White.copy(.14f))
                if (phase == AlarmPhase.RINGING) {
                    Text("第 $round 轮 · $statusMessage", color = Color.White.copy(.78f), fontSize = 12.sp, lineHeight = 17.sp)
                } else if (statusMessage.isNotBlank()) {
                    Text(statusMessage, color = Color.White.copy(.78f), fontSize = 12.sp, lineHeight = 17.sp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("全员起床进度", color = Color.White.copy(.78f), fontSize = 13.sp)
                    Text("${confirmedIds.size} / ${members.size}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = Color(0xFFFFA47D), trackColor = Color.White.copy(.17f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onStart, enabled = phase != AlarmPhase.RINGING,
                        modifier = Modifier.weight(1f).height(51.dp),
                        shape = ButtonShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, disabledContainerColor = Color.White.copy(.13f))
                    ) {
                        Icon(if (phase == AlarmPhase.RESOLVED) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(when (phase) { AlarmPhase.IDLE -> "开始叫醒测试"; AlarmPhase.RINGING -> "响铃进行中"; AlarmPhase.RESOLVED -> "再来一轮" }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onConfirmSelf, enabled = phase == AlarmPhase.RINGING && 0 !in confirmedIds,
                        modifier = Modifier.size(51.dp), shape = ButtonShape, contentPadding = PaddingValues(0.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(.24f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Check, "我已起床")
                    }
                }
            }
        }
        item(contentType = "progressHeader") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("今天的室友", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("${confirmedIds.size} 人已确认 · ${members.size - confirmedIds.size} 人待起床", color = Muted, fontSize = 12.sp)
                }
                Text("${(progress * 100).toInt()}%", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        items(members, key = { it.id }, contentType = { "member" }) { member ->
            MemberRow(
                member = member,
                isConfirmed = member.id in confirmedIds,
                phase = phase,
                onSimulateConfirm = onSimulateConfirm
            )
        }
        item(contentType = "demo") {
            Row(
                Modifier.fillMaxWidth().background(AccentPale, DemoCardShape).clickable(onClick = onAlarmTest).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.Science, null, tint = Accent)
                Column(Modifier.weight(1f)) {
                    Text("开发者测试", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("单机演示 · 室友状态尚未联网同步", color = Muted, fontSize = 11.sp)
                }
                Icon(Icons.Rounded.ArrowForward, null, tint = Accent, modifier = Modifier.size(18.dp))
            }
        }
        item(contentType = "footer") {
            Column {
                TextButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) { Text("重置测试", color = Muted) }
                Text("连坐规则：所有成员确认后闹钟才会解除；未全员确认时，每分钟自动再响。", color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
private fun MemberRow(
    member: DormMember,
    isConfirmed: Boolean,
    phase: AlarmPhase,
    onSimulateConfirm: (Int) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(44.dp).background(AvatarTints[member.id % AvatarTints.size], CircleShape), contentAlignment = Alignment.Center) {
            Text(member.name.take(1), color = Forest, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (member.id == 0) "我" else member.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                if (isConfirmed) "今天状态很棒" else if (phase == AlarmPhase.RINGING) "等待起床确认" else "准备迎接新一天",
                color = Muted, fontSize = 11.sp
            )
        }
        if (member.id != 0 && phase == AlarmPhase.RINGING && !isConfirmed) {
            TextButton(onClick = { onSimulateConfirm(member.id) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text("模拟确认", color = Accent, fontSize = 12.sp)
            }
        } else {
            LabelPill(if (isConfirmed) "已起床" else "未确认", isConfirmed)
        }
    }
}

@Composable
private fun AlarmPage(
    modifier: Modifier, alarmTime: String, alarmEnabled: Boolean, repeatDays: Set<Int>,
    exactAlarmGranted: Boolean, notificationGranted: Boolean, onOpenExactAlarmSettings: () -> Unit,
    onTimeChange: (String) -> Unit, onEnabledChange: (Boolean) -> Unit, onRepeatChange: (Set<Int>) -> Unit
) {
    var hour by remember(alarmTime) { mutableIntStateOf(alarmTime.substringBefore(":").toIntOrNull() ?: 7) }
    var minute by remember(alarmTime) { mutableIntStateOf(alarmTime.substringAfter(":").toIntOrNull() ?: 0) }
    val labels = listOf("一", "二", "三", "四", "五", "六", "日")
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(contentType = "heading") { PageHeading("闹钟", "给整个宿舍一个准时的早晨。") }
        if (!exactAlarmGranted || !notificationGranted) {
            item(contentType = "permissionWarn") {
                Column(
                    Modifier.fillMaxWidth().background(AccentPale, RowCardShape).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("闹钟可能不会响", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Accent)
                    if (!exactAlarmGranted) {
                        Text("缺少精确闹钟权限，系统可能顺延触发时间。", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        TextButton(onClick = onOpenExactAlarmSettings, contentPadding = PaddingValues(0.dp)) {
                            Text("去授权", color = Accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!notificationGranted) {
                        Text("缺少通知权限，响铃时将无法显示通知栏操作。", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
        item(contentType = "timeWheelCard") {
            Column(
                Modifier.fillMaxWidth().background(Forest, AlarmCardShape).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text("滚动选择起床时间", color = Color.White.copy(.68f), fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    TimeWheel(selected = hour, range = 24, modifier = Modifier.weight(1f)) {
                        hour = it; onTimeChange("%02d:%02d".format(it, minute))
                    }
                    Text(":", color = Color(0xFFFFB28D), fontSize = 42.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(bottom = 2.dp))
                    TimeWheel(selected = minute, range = 60, modifier = Modifier.weight(1f)) {
                        minute = it; onTimeChange("%02d:%02d".format(hour, it))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(42.dp)) {
                    Text("小时", color = Color.White.copy(.52f), fontSize = 11.sp)
                    Text("分钟", color = Color.White.copy(.52f), fontSize = 11.sp)
                }
            }
        }
        item(contentType = "switchRow") {
            Row(
                Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(17.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("启用宿舍闹钟", fontWeight = FontWeight.SemiBold)
                    Text("到点后唤醒全宿舍", color = Muted, fontSize = 12.sp)
                }
                Switch(checked = alarmEnabled, onCheckedChange = onEnabledChange, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
            }
        }
        item(contentType = "heading") { PageHeading("重复日期", "${repeatDays.size} 天 · 选择需要起床的日子") }
        item(contentType = "daysRow") {
            Row(
                Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                labels.forEachIndexed { i, label ->
                    val day = i + 1; val selected = day in repeatDays
                    Column(
                        Modifier.weight(1f).background(if (selected) Accent else Paper, DayCellShape)
                            .clickable { onRepeatChange(if (selected) repeatDays - day else repeatDays + day) }
                            .padding(vertical = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text("周$label", color = if (selected) Color.White else Muted, fontSize = 11.sp)
                        Box(Modifier.size(5.dp).background(if (selected) Color.White else Color.Transparent, CircleShape))
                    }
                }
            }
        }
        item(contentType = "footer") {
            Text("系统会按所选时间和日期安排闹钟。Android 12 及以上需要允许「闹钟和提醒」权限。", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

/**
 * 时间滚轮：数字与高亮全部在 drawBehind 里画。
 * 拖动过程中不触发任何 Compose 重组，只重绘 Canvas。
 * 位置在拖动时同步写入（无协程竞态），松手后再弹簧吸附到整格。
 */
@Composable
private fun TimeWheel(selected: Int, range: Int, modifier: Modifier = Modifier, onValueChange: (Int) -> Unit) {
    val density = LocalDensity.current
    val itemHeightPx = with(density) { 48.dp.toPx() }
    val highlightRadiusPx = with(density) { 14.dp.toPx() }
    // 用 snapshot FloatState：drawBehind 只在 draw 阶段读，拖动时不重组
    val position = remember { mutableFloatStateOf(selected.toFloat()) }
    val committed = remember { mutableIntStateOf(selected) }
    val textMeasurer = rememberTextMeasurer()
    val digitStyle = remember {
        TextStyle(
            color = Color.White,
            fontSize = 31.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
    val digitLayouts = remember(range, textMeasurer, digitStyle) {
        // 只测量 10 个单字，双位数用两次绘制拼出来，把 24/60 次测量降到 10 次
        (0..9).map { n ->
            textMeasurer.measure(text = n.toString(), style = digitStyle)
        }
    }

    LaunchedEffect(selected) {
        if (selected != committed.intValue) {
            committed.intValue = selected
            position.floatValue = selected.toFloat()
        }
    }

    // 同步累加，避免多个 launch 读到旧值互相覆盖
    val dragState = rememberDraggableState { delta ->
        position.floatValue -= delta / itemHeightPx
    }

    Box(
        modifier = modifier
            .height(180.dp)
            .clipToBounds()
            .draggable(
                orientation = Orientation.Vertical,
                state = dragState,
                onDragStopped = { velocity ->
                    val start = position.floatValue
                    val velocityItems = velocity / itemHeightPx
                    val projected = start - velocityItems * 0.22f
                    val target = projected.roundToInt()
                    // 松手后弹簧吸附；回调里每帧把动画值写回 position
                    val animatable = Animatable(start)
                    animatable.animateTo(
                        targetValue = target.toFloat(),
                        animationSpec = spring(dampingRatio = 1f, stiffness = 400f)
                    ) {
                        position.floatValue = value
                    }
                    // 落到精确整格，消除浮点误差
                    position.floatValue = target.toFloat()
                    val normalized = ((target % range) + range) % range
                    committed.intValue = normalized
                    if (normalized != selected) {
                        onValueChange(normalized)
                    }
                }
            )
            .drawBehind {
                val centerY = size.height / 2f
                val centerX = size.width / 2f
                val barWidth = size.width * 0.72f
                val barHeight = itemHeightPx
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.12f),
                    topLeft = Offset((size.width - barWidth) / 2f, centerY - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(highlightRadiusPx)
                )

                val pos = position.floatValue
                val base = pos.roundToInt()
                // 180dp 高 / 48dp 格 ≈ 可见 3.75 格，±2 足够覆盖；
                // 120Hz 下少画 2 个数位，每帧省约 30% 文字绘制
                for (slot in -2..2) {
                    val itemIndex = base + slot
                    val number = ((itemIndex % range) + range) % range
                    val delta = itemIndex - pos
                    val progress = abs(delta).coerceIn(0f, 1f)
                    val scale = 1f - 0.26f * progress
                    val alpha = 1f - 0.55f * progress
                    // 双位数用 2 个单字布局拼画，digitLayouts 只保留 0-9
                    val tensLayout = digitLayouts[number / 10]
                    val onesLayout = digitLayouts[number % 10]
                    val digitGap = itemHeightPx * 0.04f
                    val textW = (tensLayout.size.width + digitGap + onesLayout.size.width) * scale
                    val textH = maxOf(tensLayout.size.height, onesLayout.size.height) * scale
                    translate(
                        left = centerX - textW / 2f,
                        top = centerY + delta * itemHeightPx - textH / 2f
                    ) {
                        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero) {
                            drawText(
                                textLayoutResult = tensLayout,
                                brush = SolidColor(Color.White),
                                alpha = alpha
                            )
                            drawText(
                                textLayoutResult = onesLayout,
                                brush = SolidColor(Color.White),
                                alpha = alpha,
                                topLeft = Offset(tensLayout.size.width + digitGap, 0f)
                            )
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {}
}

@Composable
private fun DormPage(modifier: Modifier, members: List<DormMember>) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(contentType = "heading") { PageHeading("宿舍", "一起起床，开启新的一天。") }
        item(contentType = "dormCard") {
            Column(
                Modifier.fillMaxWidth().background(Forest, AlarmCardShape).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(17.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Hotel, null, tint = Color(0xFFFFB28D), modifier = Modifier.size(25.dp))
                    LabelPill("${members.size} 位成员", true)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("我的宿舍", color = Color.White.copy(.63f), fontSize = 12.sp)
                    Text("早八小分队", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = Color.White.copy(.14f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("成员", color = Color.White.copy(.6f), fontSize = 11.sp)
                        Text("${members.size} / 4", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("邀请码", color = Color.White.copy(.6f), fontSize = 11.sp)
                        Text("EARLY2026", color = Color(0xFFFFB28D), fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
            }
        }
        item(contentType = "heading") { PageHeading("成员名单", "一起承担早起挑战。") }
        items(members, key = { it.id }, contentType = { "member" }) { member ->
            DormMemberRow(member)
        }
        item(contentType = "footer") {
            Text("当前邀请码仅用于界面展示，暂不支持其他设备加入。", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DormMemberRow(member: DormMember) {
    Row(
        Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(43.dp).background(AvatarTints[member.id % AvatarTints.size], CircleShape), contentAlignment = Alignment.Center) {
            Text(member.name.take(1), color = Forest, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (member.id == 0) "我" else member.name, fontWeight = FontWeight.SemiBold)
            Text(if (member.id == 0) "本机成员" else "宿舍成员", color = Muted, fontSize = 11.sp)
        }
        if (member.id == 0) LabelPill("你", true) else Icon(Icons.Rounded.Check, null, tint = Green, modifier = Modifier.size(19.dp))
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
    Box(Modifier.background(if (done) Color(0xFFDCEBE2) else Color.White.copy(.14f), CircleShape).padding(horizontal = 11.dp, vertical = 7.dp)) {
        Text(text, color = if (done) Green else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
