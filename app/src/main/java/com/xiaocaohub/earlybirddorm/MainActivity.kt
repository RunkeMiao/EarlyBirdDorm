package com.xiaocaohub.earlybirddorm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.content.edit
import kotlinx.coroutines.launch
import com.xiaocaohub.earlybirddorm.ui.glass.Liquid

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
        // 启用沉浸式 Edge-to-Edge 边缘到边缘显示
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)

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

    // 账号登录态与动态弹窗
    val userRepository = remember { UserRepository.getInstance(context) }
    var loggedIn by remember { mutableStateOf(userRepository.currentUserId != null) }
    var showAuthDialog by remember { mutableStateOf(false) }

    if (showAuthDialog && !loggedIn) {
        LoginScreen(
            onLoggedIn = {
                loggedIn = true
                showAuthDialog = false
            },
            onClose = {
                showAuthDialog = false
            }
        )
        return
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
    val alarms by viewModel.alarms.collectAsState()
    val displayAlarmTime = alarms.firstOrNull { it.enabled }?.time
        ?: alarms.firstOrNull()?.time ?: "--:--"
    val displayAlarmEnabled = alarms.any { it.enabled }
    if (!settingsLoaded) {
        // 兜底分支：正常情况下遮罩揭幕时 Room 已就绪，用户看不到这里
        Box(Modifier.fillMaxSize())
        return
    }
    val confirmed = remember(settings.confirmedIdsCsv) { parseStringCsv(settings.confirmedIdsCsv) }

    // 成员视图：真实宿舍成员优先，未入宿舍为空
    val memberUserId = userRepository.currentUserId.orEmpty()
    val myDorm by remember(memberUserId, loggedIn) {
        if (memberUserId.isNotEmpty() && loggedIn) {
            userRepository.myDormFlow(memberUserId)
        } else {
            kotlinx.coroutines.flow.flowOf(null)
        }
    }.collectAsState(initial = null)
    val dormMembers by remember(myDorm?.id) {
        val dormId = myDorm?.id
        if (dormId != null) {
            userRepository.membersFlow(dormId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())
    val visibleAlarms = remember(alarms, loggedIn, myDorm) {
        if (!loggedIn || myDorm == null) alarms.filter { it.isPersonal }
        else alarms
    }
    val memberViews = remember(myDorm, dormMembers, memberUserId) {
        val dorm = myDorm
        if (dorm != null && dormMembers.isNotEmpty()) {
            dormMembers.map {
                MemberView(it.userId, it.nickname, it.userId == memberUserId)
            }
        } else {
            emptyList()
        }
    }

    val isOwner = remember(myDorm, dormMembers, memberUserId) {
        val dorm = myDorm
        if (dorm != null) {
            dorm.ownerId == memberUserId || dormMembers.firstOrNull { it.userId == memberUserId }?.isOwner == true
        } else {
            true
        }
    }
    val phase = remember(settings.phase) {
        runCatching { AlarmPhase.valueOf(settings.phase) }.getOrDefault(AlarmPhase.IDLE)
    }
    val pageTransitionSpec = remember { tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing) }
    val navigateTo: (AppPage) -> Unit = remember(scope, pagerState) {
        { page -> scope.launch { pagerState.animateScrollToPage(page.ordinal, animationSpec = pageTransitionSpec) } }
    }
    val onStart = remember(viewModel, context) { { viewModel.startSimulation(context) } }
    val onReset = remember(viewModel, context) { { viewModel.resetSimulation(context) } }
    val onOpenAlarm = remember(navigateTo) { { navigateTo(AppPage.ALARM) } }
    // 确认身份 = userId（真实宿舍成员 uuid / 演示成员 "0".."3"）
    val onConfirmMember = remember(viewModel, context) {
        { id: String -> viewModel.confirmMember(id, context) }
    }
    val personalMode = !loggedIn || myDorm == null
    val onAlarmAdd = remember(viewModel, context, personalMode) { { time: String, days: Set<Int>, label: String, enabled: Boolean -> viewModel.addAlarm(time, days, label, enabled, context, personalMode) } }
    val onAlarmUpdate = remember(viewModel, context) { { id: Long, time: String, days: Set<Int>, label: String, enabled: Boolean, personal: Boolean -> viewModel.updateAlarm(id, time, days, label, enabled, context, personal) } }
    val onAlarmToggle = remember(viewModel, context) {
        { id: Long, enabled: Boolean ->
            viewModel.toggleAlarm(id, enabled, context)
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
    val onAlarmDelete = remember(viewModel, context) {
        { id: Long -> viewModel.deleteAlarm(id, context) }
    }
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
                // 回前台补注册全部启用闹钟（授权后返回、被系统清理等场景）。
                // 注意必须由数据库直读后注册：冷启动首帧 StateFlow 还是
                // initialValue（默认值），用它注册会覆盖用户真实设置
                viewModel.rearmAllAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(phase, confirmed.size) {
        if (phase == AlarmPhase.RINGING && confirmed.size < memberViews.size &&
            !RingingService.isPlaying && !RingingService.isPausedByUser
        ) {
            runCatching {
                RingingService.startFromApp(context)
                AlarmScheduler.scheduleReminder(context)
            }
        }
    }
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.statusBars,
        bottomBar = {
            AppBottomBar(pagerState = pagerState, navigateTo = navigateTo)
        }
    ) { pad ->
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
                    modifier = Modifier.padding(pad),
                    alarmTime = displayAlarmTime,
                    alarmEnabled = displayAlarmEnabled,
                    isInDorm = myDorm != null,
                    members = memberViews,
                    confirmedIds = confirmed,
                    phase = phase,
                    round = settings.round,
                    statusMessage = settings.statusMessage,
                    onConfirmMember = onConfirmMember,
                    onOpenAlarm = onOpenAlarm,
                    onRequestDorm = {
                        if (!loggedIn) showAuthDialog = true
                        else scope.launch { pagerState.animateScrollToPage(AppPage.DORM.ordinal) }
                    }
                )
                AppPage.ALARM -> AlarmPage(
                    Modifier.padding(pad), visibleAlarms,
                    canManagePersonal = !loggedIn || myDorm == null,
                    isOwner = !loggedIn || myDorm == null || isOwner,
                    exactAlarmGranted = exactAlarmGranted,
                    notificationGranted = notificationGranted,
                    onOpenExactAlarmSettings = { AlarmScheduler.openExactAlarmSettings(context) },
                    onAdd = onAlarmAdd,
                    onUpdate = onAlarmUpdate,
                    onToggle = onAlarmToggle,
                    onDelete = onAlarmDelete,
                )
                AppPage.DORM -> DormPage(
                    modifier = Modifier.padding(pad),
                    loggedIn = loggedIn,
                    onRequestLogin = { showAuthDialog = true },
                    onLoggedOut = {
                        userRepository.logout()
                        loggedIn = false
                    }
                )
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

    Surface(
        color = CardSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(76.dp)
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
                            .semantics {
                                contentDescription = pair.second
                                selected = index == selectedPage
                                role = Role.Tab
                            }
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
}

@Composable
private fun HomePage(
    modifier: Modifier,
    alarmTime: String,
    alarmEnabled: Boolean,
    isInDorm: Boolean,
    members: List<MemberView>,
    confirmedIds: Set<String>,
    phase: AlarmPhase,
    round: Int,
    statusMessage: String,
    onConfirmMember: (String) -> Unit,
    onOpenAlarm: () -> Unit,
    onRequestDorm: () -> Unit
) {
    val selfId = members.firstOrNull { it.isMe }?.id ?: "me"
    val matched = confirmedIds.count { id -> members.any { it.id == id } }
    val progress = if (members.isEmpty()) 0f else (matched.toFloat() / members.size).coerceIn(0f, 1f)
    val hour = alarmTime.substringBefore(":").toIntOrNull() ?: 7
    val amPm = if (hour < 12) "AM" else "PM"

    LazyColumn(
        modifier = modifier.fillMaxSize(),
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
                            Text(if (isInDorm) "宿舍晨间闹钟" else "个人晨间闹钟", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (alarmEnabled) "每天准时叫醒" else "闹钟暂未开启", color = Color.White.copy(.6f), fontSize = 11.sp)
                        }
                    }
                    if (isInDorm) {
                        LabelPill(when (phase) { AlarmPhase.IDLE -> "准备中"; AlarmPhase.RINGING -> "正在响铃"; AlarmPhase.RESOLVED -> "全员起床" }, phase == AlarmPhase.RESOLVED)
                    }
                }
                Row(
                    Modifier.clip(DayCellShape).clickable(onClick = onOpenAlarm).padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(alarmTime, color = Color.White, fontSize = 62.sp, lineHeight = 68.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
                    Text(amPm, color = Color.White.copy(.55f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 11.dp))
                    Icon(Icons.Rounded.ArrowForward, contentDescription = "打开闹钟设置", tint = Color.White.copy(.55f), modifier = Modifier.padding(bottom = 13.dp).size(16.dp))
                }

                if (isInDorm) {
                    HorizontalDivider(color = Color.White.copy(.14f))
                    if (phase == AlarmPhase.RINGING) {
                        Text("第 $round 轮 · $statusMessage", color = Color.White.copy(.78f), fontSize = 12.sp, lineHeight = 17.sp)
                    } else if (statusMessage.isNotBlank()) {
                        Text(statusMessage, color = Color.White.copy(.78f), fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("全员起床进度", color = Color.White.copy(.78f), fontSize = 13.sp)
                        Text("$matched / ${members.size}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = Color(0xFFFFA47D), trackColor = Color.White.copy(.17f))
                    if (phase == AlarmPhase.RINGING) {
                        Button(
                            onClick = { onConfirmMember(selfId) },
                            enabled = selfId !in confirmedIds,
                            modifier = Modifier.fillMaxWidth().height(51.dp),
                            shape = ButtonShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, disabledContainerColor = Color.White.copy(.13f))
                        ) {
                            Icon(Icons.Rounded.Check, "我已起床", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(if (selfId in confirmedIds) "你已打卡起床" else "我已起床", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (phase == AlarmPhase.RINGING) {
                    HorizontalDivider(color = Color.White.copy(.14f))
                    Button(
                        onClick = { onConfirmMember(selfId) },
                        modifier = Modifier.fillMaxWidth().height(51.dp),
                        shape = ButtonShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Icon(Icons.Rounded.Check, "我已起床", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("我已起床（停铃）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (isInDorm) {
            item(contentType = "progressHeader") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("今天的室友", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("$matched 人已确认 · ${members.size - matched} 人待起床", color = Muted, fontSize = 12.sp)
                    }
                    Text("${(progress * 100).toInt()}%", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            items(members, key = { it.id }, contentType = { "member" }) { member ->
                MemberRow(
                    member = member,
                    isConfirmed = member.id in confirmedIds,
                    phase = phase,
                    onConfirmMember = onConfirmMember
                )
            }
        } else {
        item(contentType = "promoCard") {
                Row(
                    Modifier.fillMaxWidth().background(AccentPale, RowCardShape).clickable(onClick = onRequestDorm).padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(Modifier.size(44.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Groups, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("解锁【宿舍连坐叫醒】", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ink)
                        Text("加入或创建宿舍后，可与舍友共享闹钟。一人到点响铃，全员连坐清醒！", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    Icon(Icons.Rounded.ArrowForward, null, tint = Accent, modifier = Modifier.size(18.dp))
                }
            }
        }
        item(contentType = "footer") {
            Text("连坐规则：所有成员确认后闹钟才会解除；未全员确认时，每分钟自动再响。", color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun MemberRow(
    member: MemberView,
    isConfirmed: Boolean,
    phase: AlarmPhase,
    onConfirmMember: (String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(44.dp).background(AvatarTints[(member.id.hashCode() and 0x7fffffff) % AvatarTints.size], CircleShape), contentAlignment = Alignment.Center) {
            Text(member.name.take(1), color = Forest, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                if (member.isMe && member.name != "我") "${member.name}（我）" else member.name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                if (isConfirmed) "今天状态很棒" else if (phase == AlarmPhase.RINGING) "等待起床确认" else "准备迎接新一天",
                color = Muted, fontSize = 11.sp
            )
        }
        if (!member.isMe && phase == AlarmPhase.RINGING && !isConfirmed) {
            // 替其他舍友代确认清醒
            TextButton(onClick = { onConfirmMember(member.id) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(
                    "代确认",
                    color = Accent,
                    fontSize = 12.sp
                )
            }
        } else {
            LabelPill(if (isConfirmed) "已起床" else "未确认", isConfirmed)
        }
    }
}

@Composable
private fun AlarmPage(
    modifier: Modifier,
    alarms: List<AlarmEntity>,
    canManagePersonal: Boolean,
    isOwner: Boolean,
    exactAlarmGranted: Boolean,
    notificationGranted: Boolean,
    onOpenExactAlarmSettings: () -> Unit,
    onAdd: (String, Set<Int>, String, Boolean) -> Unit,
    onUpdate: (Long, String, Set<Int>, String, Boolean, Boolean) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val context = LocalContext.current
    // null=列表视图；非 null=编辑器（alarm 为 null 时表示新建）
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var creating by remember { mutableStateOf(false) }

    if (creating || editing != null) {
        // 返回键/手势直接退出编辑器（编辑器状态下切走 tab 会保留状态，避免卡死）
        androidx.activity.compose.BackHandler {
            creating = false
            editing = null
        }
        AlarmEditor(
            modifier = modifier,
            alarm = editing,
            onCancel = { creating = false; editing = null },
                    onSave = { time, days, label, enabled ->
                val target = editing
                if (target == null) {
                    onAdd(time, days, label, enabled)
                } else {
                    onUpdate(target.id, time, days, label, enabled, target.isPersonal)
                }
                creating = false
                editing = null
            },
            onDelete = { id ->
                onDelete(id)
                creating = false
                editing = null
            },
        )
        return
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(contentType = "heading") {
            PageHeading(
                "闹钟",
                when {
                    canManagePersonal -> "本机个人闹钟，不会同步到宿舍。"
                    alarms.any { it.isPersonal } -> "管理宿舍共享闹钟，也可查看本机个人闹钟。"
                    else -> "管理宿舍共享的起床时间与重复日期。"
                }
            )
        }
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
        items(alarms, key = { it.id }, contentType = { "alarm" }) { alarm ->
            AlarmRow(
                alarm = alarm,
                onToggle = { enabled ->
                    if (alarm.isPersonal || isOwner) {
                        onToggle(alarm.id, enabled)
                    } else {
                        android.widget.Toast.makeText(context, "只有房主（管理端）可以操作闹钟", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onClick = {
                    if (alarm.isPersonal || isOwner) {
                        editing = alarm
                    } else {
                        android.widget.Toast.makeText(context, "只有房主（管理端）可以编辑闹钟", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
        if (isOwner || canManagePersonal) {
            item(contentType = "addAlarm") {
                Row(
                    Modifier.fillMaxWidth().background(CardSurface, RowCardShape)
                        .clickable { creating = true }.padding(17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.size(28.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) {
                        Text("+", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("添加闹钟", fontWeight = FontWeight.SemiBold, color = Accent)
                }
            }
        }
        item(contentType = "footer") {
            Text(
                "每个闹钟独立注册、到点全员确认解除（连坐）。Android 12 及以上需要允许「闹钟和提醒」权限。",
                color = Muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun AlarmRow(alarm: AlarmEntity, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(CardSurface, RowCardShape).clickable(onClick = onClick).padding(17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(alarm.time, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    if ((alarm.time.substringBefore(":").toIntOrNull() ?: 0) < 12) "AM" else "PM",
                    color = Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }
            Text(
                listOfNotNull(
                    alarm.label.ifBlank { null },
                    repeatSummary(parseIntCsv(alarm.repeatDaysCsv))
                ).joinToString(" · "),
                color = Muted,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = alarm.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
        )
    }
}

private fun repeatSummary(days: Set<Int>): String {
    if (days.isEmpty()) return "未选重复日"
    if (days == setOf(1, 2, 3, 4, 5)) return "工作日"
    if (days.size == 7) return "每天"
    val names = listOf("一", "二", "三", "四", "五", "六", "日")
    return days.sorted().joinToString("、") { "周${names[it - 1]}" }
}

@Composable
private fun AlarmEditor(
    modifier: Modifier,
    alarm: AlarmEntity?,
    onCancel: () -> Unit,
    onSave: (String, Set<Int>, String, Boolean) -> Unit,
    onDelete: (Long) -> Unit
) {
    var hour by remember(alarm?.id) {
        mutableIntStateOf(alarm?.time?.substringBefore(":")?.toIntOrNull() ?: 7)
    }
    var minute by remember(alarm?.id) {
        mutableIntStateOf(alarm?.time?.substringAfter(":")?.toIntOrNull() ?: 0)
    }
    var label by remember(alarm?.id) { mutableStateOf(alarm?.label ?: "") }
    var days by remember(alarm?.id) {
        mutableStateOf(
            if (alarm != null) parseIntCsv(alarm.repeatDaysCsv) else setOf(1, 2, 3, 4, 5)
        )
    }
    var enabled by remember(alarm?.id) { mutableStateOf(alarm?.enabled ?: true) }
    val labels = listOf("一", "二", "三", "四", "五", "六", "日")

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(contentType = "heading") {
            PageHeading(
                if (alarm == null) "添加闹钟" else "编辑闹钟",
                if (alarm == null) "为宿舍安排一个新的起床时间" else "调整这个闹钟的时间与重复日"
            )
        }
        item(contentType = "timeWheelCard") {
            Column(
                Modifier.fillMaxWidth().background(Forest, AlarmCardShape).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text("滚动选择起床时间", color = Color.White.copy(.68f), fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    TimeWheel(selected = hour, range = 24, modifier = Modifier.weight(1f)) { hour = it }
                    Text(":", color = Color(0xFFFFB28D), fontSize = 42.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(bottom = 2.dp))
                    TimeWheel(selected = minute, range = 60, modifier = Modifier.weight(1f)) { minute = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(42.dp)) {
                    Text("小时", color = Color.White.copy(.52f), fontSize = 11.sp)
                    Text("分钟", color = Color.White.copy(.52f), fontSize = 11.sp)
                }
            }
        }
        item(contentType = "daysRow") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("重复日期", fontWeight = FontWeight.SemiBold, color = Ink)
                Row(
                    Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    labels.forEachIndexed { i, labelName ->
                        val day = i + 1; val selected = day in days
                        Column(
                            Modifier.weight(1f).background(if (selected) Accent else Paper, DayCellShape)
                                .clickable { days = if (selected) days - day else days + day }
                                .padding(vertical = 11.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text("周$labelName", color = if (selected) Color.White else Muted, fontSize = 11.sp)
                            Box(Modifier.size(5.dp).background(if (selected) Color.White else Color.Transparent, CircleShape))
                        }
                    }
                }
            }
        }
        item(contentType = "labelField") {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("备注（可选），如「早八课」") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = Muted.copy(alpha = 0.4f),
                    focusedLabelColor = Accent,
                    unfocusedLabelColor = Muted,
                    focusedTextColor = Ink,
                    unfocusedTextColor = Ink,
                    cursorColor = Accent
                )
            )
        }
        item(contentType = "switchRow") {
            Row(
                Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(17.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("启用闹钟", fontWeight = FontWeight.SemiBold)
                    Text("到点后唤醒全宿舍", color = Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
        }
        item(contentType = "actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DormActionButton(
                    text = "保存闹钟",
                    enabled = days.isNotEmpty(),
                    dark = false
                ) {
                    onSave("%02d:%02d".format(hour, minute), days, label.trim(), enabled)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onCancel) {
                        Text("取消", color = Muted, fontWeight = FontWeight.SemiBold)
                    }
                    if (alarm != null) {
                        TextButton(onClick = { onDelete(alarm.id) }) {
                            Text("删除闹钟", color = Liquid.AccentDeep, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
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
private fun DormPage(
    modifier: Modifier,
    loggedIn: Boolean,
    onRequestLogin: () -> Unit,
    onLoggedOut: () -> Unit
) {
    val context = LocalContext.current
    val userRepository = remember { UserRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val userId = userRepository.currentUserId.orEmpty()

    var user by remember { mutableStateOf<UserEntity?>(null) }
    LaunchedEffect(userId, loggedIn) {
        if (loggedIn) {
            user = userRepository.currentUser()
        } else {
            user = null
        }
    }

    // 订阅本地表：接入后端后由同步层写入同一套表，UI 零改动
    val myDorm by remember(userId, loggedIn) {
        if (userId.isNotEmpty() && loggedIn) {
            userRepository.myDormFlow(userId)
        } else {
            kotlinx.coroutines.flow.flowOf(null)
        }
    }.collectAsState(initial = null)
    val members by remember(myDorm?.id) {
        val dormId = myDorm?.id
        if (dormId != null) {
            userRepository.membersFlow(dormId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())

    var createName by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(contentType = "heading") { PageHeading("宿舍", "一起起床，开启新的一天。") }

        // 我的账号
        item(contentType = "account") {
            Row(
                Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(43.dp).background(AvatarTints[0], CircleShape), contentAlignment = Alignment.Center) {
                    Text(if (loggedIn) (user?.nickname ?: "?").take(1) else "?", color = Forest, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (loggedIn) (user?.nickname ?: "已登录") else "体验用户（未登录）", fontWeight = FontWeight.SemiBold)
                    Text(if (loggedIn) "@${user?.username ?: ""}" else "登录后即可与舍友联机连坐", color = Muted, fontSize = 11.sp)
                }
                if (loggedIn) {
                    TextButton(onClick = {
                        userRepository.logout()
                        onLoggedOut()
                    }) {
                        Text("退出登录", color = Muted, fontSize = 12.sp)
                    }
                } else {
                    Button(
                        onClick = onRequestLogin,
                        shape = ButtonShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("登录 / 注册", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (!loggedIn) {
            item(contentType = "loginPrompt") {
                Column(
                    Modifier.fillMaxWidth().background(Forest, AlarmCardShape).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Rounded.Groups, null, tint = Color(0xFFFFB28D), modifier = Modifier.size(32.dp))
                    Text("解锁宿舍联机功能", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("登录后可以与舍友建立专属宿舍、共享闹钟配置、实时进行清醒确认。", color = Color.White.copy(.78f), fontSize = 13.sp, lineHeight = 18.sp)
                    Button(
                        onClick = onRequestLogin,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = ButtonShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("登录 / 注册账号", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            val dorm = myDorm
            if (dorm == null) {
                item(contentType = "createDorm") {
                    Column(
                        Modifier.fillMaxWidth().background(Forest, AlarmCardShape).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("创建宿舍", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("成为房主，生成邀请码拉舍友一起连坐", color = Color.White.copy(.63f), fontSize = 12.sp)
                        DormTextField(value = createName, onValueChange = { createName = it }, label = "宿舍名称，如 302 早八宿舍")
                        DormActionButton(text = "创建宿舍", enabled = createName.isNotBlank()) {
                            scope.launch {
                                when (val r = userRepository.createDorm(createName)) {
                                    is ApiResult.Ok -> {
                                        createName = ""
                                        message = "宿舍创建成功，把邀请码发给舍友吧"
                                    }
                                    is ApiResult.Err -> message = r.message
                                }
                            }
                        }
                    }
                }
                item(contentType = "joinDorm") {
                    Column(
                        Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("加入宿舍", fontWeight = FontWeight.Bold, color = Ink)
                        Text("输入舍友分享的 6 位邀请码", color = Muted, fontSize = 12.sp)
                        DormTextField(value = joinCode, onValueChange = { joinCode = it }, label = "邀请码", dark = false)
                        DormActionButton(text = "加入宿舍", enabled = joinCode.isNotBlank(), dark = false) {
                            scope.launch {
                                when (val r = userRepository.joinDorm(joinCode)) {
                                    is ApiResult.Ok -> {
                                        joinCode = ""
                                        message = "已加入「${r.data.name}」"
                                    }
                                    is ApiResult.Err -> message = r.message
                                }
                            }
                        }
                    }
                }
            } else {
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
                            Text(dorm.name, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider(color = Color.White.copy(.14f))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("邀请码", color = Color.White.copy(.6f), fontSize = 11.sp)
                                Text(dorm.inviteCode, color = Color(0xFFFFB28D), fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            }
                            TextButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("邀请码", dorm.inviteCode)
                                )
                                android.widget.Toast.makeText(context, "邀请码已复制", android.widget.Toast.LENGTH_SHORT).show()
                            }) {
                                Text("复制", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                item(contentType = "heading") { PageHeading("成员名单", "一起承担早起挑战。") }
                items(members, key = { it.userId }, contentType = { "member" }) { member ->
                    DormMemberRow(member, myUserId = userId)
                }
                item(contentType = "leave") {
                    TextButton(onClick = {
                        scope.launch {
                            when (val r = userRepository.leaveDorm(dorm.id)) {
                                is ApiResult.Ok -> message = "已退出宿舍"
                                is ApiResult.Err -> message = r.message
                            }
                        }
                    }) {
                        Text("退出宿舍", color = Liquid.AccentDeep, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        message?.let { msg ->
            item(contentType = "message") {
                Text(msg, color = Liquid.AccentDeep, fontSize = 13.sp)
            }
        }

    }
}

@Composable
fun DormTextField(value: String, onValueChange: (String) -> Unit, label: String, dark: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = if (dark) {
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFFFFB28D),
                unfocusedBorderColor = Color.White.copy(.24f),
                focusedLabelColor = Color(0xFFFFB28D),
                unfocusedLabelColor = Color.White.copy(.5f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White.copy(.85f),
                cursorColor = Color(0xFFFFB28D)
            )
        } else {
            // 浅色卡片用深色文字，保证可读（白字白底是事故）
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Liquid.AccentDeep,
                unfocusedBorderColor = Muted.copy(alpha = 0.5f),
                focusedLabelColor = Liquid.AccentDeep,
                unfocusedLabelColor = Muted,
                focusedTextColor = Ink,
                unfocusedTextColor = Ink,
                cursorColor = Liquid.AccentDeep
            )
        }
    )
}

@Composable
private fun DormActionButton(text: String, enabled: Boolean = true, dark: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    // 禁用态要按卡片底色区分：深色卡用白色半透明，浅色卡用灰色，
                    // 否则浅色卡上按钮整块隐形（真机反馈：空输入框下方一片空）
                    !enabled && dark -> Color.White.copy(.14f)
                    !enabled -> Muted.copy(alpha = 0.18f)
                    dark -> Color(0xFFFFB28D)
                    else -> Forest
                }
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = when {
                !enabled && dark -> Color.White.copy(.5f)
                !enabled -> Muted
                dark -> Color(0xFF17231F)
                else -> Color.White
            },
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun DormMemberRow(member: DormMemberEntity, myUserId: String) {
    val isMe = member.userId == myUserId
    Row(
        Modifier.fillMaxWidth().background(CardSurface, RowCardShape).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(43.dp).background(AvatarTints[(member.nickname.hashCode() and 0x7fffffff) % AvatarTints.size], CircleShape), contentAlignment = Alignment.Center) {
            Text(member.nickname.take(1), color = Forest, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (isMe) "${member.nickname}（我）" else member.nickname, fontWeight = FontWeight.SemiBold)
            Text(if (member.isOwner) "房主" else "宿舍成员", color = Muted, fontSize = 11.sp)
        }
        if (member.isOwner) LabelPill("房主", true) else if (isMe) LabelPill("你", true)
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
