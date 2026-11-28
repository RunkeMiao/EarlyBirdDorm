package com.xiaocaohub.earlybirddorm

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ShieldMoon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import com.xiaocaohub.earlybirddorm.ui.glass.AccentButton
import com.xiaocaohub.earlybirddorm.ui.glass.GlassCard
import com.xiaocaohub.earlybirddorm.ui.glass.IconChip
import com.xiaocaohub.earlybirddorm.ui.glass.Liquid
import com.xiaocaohub.earlybirddorm.ui.glass.StatusPill

// 主界面与权限引导页共用的偏好文件及键（与首启标记同库）
internal const val PREFS_NAME = "ebd_settings"
internal const val KEY_PERMISSION_SETUP_COMPLETED = "permission_setup_completed"
internal const val KEY_AUTOSTART_SELF_CONFIRMED = "autostart_self_confirmed"
internal const val KEY_LAST_SEEN_BOOT_COUNT = "last_seen_boot_count"
internal const val KEY_LAST_BOOT_HANDLED_COUNT = "last_boot_handled_count"

/** 当前系统启动计数（BOOT_COUNT，公开设置），读不到返回 -1 */
internal fun currentBootCount(context: Context): Int = try {
    Settings.Global.getInt(
        context.contentResolver,
        Settings.Global.BOOT_COUNT
    )
} catch (e: Exception) {
    -1
}

/** 自启动判定结果：抽成纯函数以便单测 */
internal data class AutoStartEvaluation(
    val satisfied: Boolean,
    /** 首次评估本轮开机：调用方应记录 seen，防止同轮内反复撤销 */
    val recordSeenBoot: Boolean,
    /** 本轮开机未收到开机广播：自启动链路失效，撤销用户自述 */
    val clearSelfConfirmed: Boolean
)

// 自启动唯一影响的是重启后 BOOT_COMPLETED 能否送达（闹钟恢复依赖它），
// 所以验证"结果"而非权限开关（各家 ROM 无公开 API）：BootReceiver 在
// BOOT_COMPLETED 时记录当轮计数；App 打开时若发现已进入新一轮开机却
// 没有该记录，即判定自启动链路失效，强制重新索取授权。
// - BOOT_COUNT 不可读（-1）→ 退化为纯自述
// - 同轮开机已评估过且失败 → 用户自述作为逃生通道（防个别 ROM 漏发广播误伤）
internal fun evaluateAutoStart(
    currentBoot: Int,
    handledBoot: Int,
    seenBoot: Int,
    selfConfirmed: Boolean
): AutoStartEvaluation = when {
    currentBoot < 0 ->
        AutoStartEvaluation(selfConfirmed, recordSeenBoot = false, clearSelfConfirmed = false)
    handledBoot == currentBoot ->
        AutoStartEvaluation(true, recordSeenBoot = false, clearSelfConfirmed = false)
    seenBoot != currentBoot ->
        AutoStartEvaluation(false, recordSeenBoot = true, clearSelfConfirmed = true)
    else ->
        AutoStartEvaluation(selfConfirmed, recordSeenBoot = false, clearSelfConfirmed = false)
}

/** 自启动是否满足进入要求：开机结果验证为准、用户自述兜底。
 *  有副作用：首次评估本轮开机时记录 seen；判定失效时撤销自述（触发重新索取）。 */
fun isAutoStartSatisfied(context: Context): Boolean {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val currentBoot = currentBootCount(context)
    val evaluation = evaluateAutoStart(
        currentBoot = currentBoot,
        handledBoot = prefs.getInt(KEY_LAST_BOOT_HANDLED_COUNT, -1),
        seenBoot = prefs.getInt(KEY_LAST_SEEN_BOOT_COUNT, -1),
        selfConfirmed = prefs.getBoolean(KEY_AUTOSTART_SELF_CONFIRMED, false)
    )

    if (evaluation.recordSeenBoot || evaluation.clearSelfConfirmed) {
        prefs.edit {
            if (evaluation.recordSeenBoot) putInt(KEY_LAST_SEEN_BOOT_COUNT, currentBoot)
            if (evaluation.clearSelfConfirmed) putBoolean(KEY_AUTOSTART_SELF_CONFIRMED, false)
        }
    }

    return evaluation.satisfied
}

@Composable
fun PermissionPromptScreen(
    onAllPermissionsGranted: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    var exactAlarmGranted by remember { mutableStateOf(hasExactAlarmPermission(context)) }
    var notificationGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var batteryOptimizationsIgnored by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var autoStartSatisfied by remember { mutableStateOf(isAutoStartSatisfied(context)) }

    // 自启动无公开 API 可查：引导用户去设置页开启，返回后要求显式确认；
    // 真实有效性靠重启后 BootReceiver 是否运行来验证（isAutoStartSatisfied）
    var awaitingAutoStartReturn by remember { mutableStateOf(false) }
    var showAutoStartDialog by remember { mutableStateOf(false) }

    fun refreshVerifiableStates() {
        exactAlarmGranted = hasExactAlarmPermission(context)
        notificationGranted = hasNotificationPermission(context)
        batteryOptimizationsIgnored = isIgnoringBatteryOptimizations(context)
        autoStartSatisfied = isAutoStartSatisfied(context)
    }

    val allGranted = exactAlarmGranted && notificationGranted && batteryOptimizationsIgnored && autoStartSatisfied

    // 部分机型的授权入口是悬浮对话框，应用不会走 onPause/onResume，
    // 仅靠 ON_RESUME 刷新会漏；页面存续期间轮询实测，任何途径的授权/撤销都能及时反映。
    // 一秒兜底检查覆盖不会触发生命周期回调的厂商授权弹窗；返回前台时仍立即刷新。
    LaunchedEffect(Unit) {
        while (true) {
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                refreshVerifiableStates()
            }
            delay(1_000)
        }
    }

    // 从系统设置返回时刷新权限状态；刚去过自启动设置页则弹确认，杜绝"点一下就算已授权"
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshVerifiableStates()
                if (awaitingAutoStartReturn && !autoStartSatisfied) {
                    awaitingAutoStartReturn = false
                    showAutoStartDialog = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val grantedCount = listOf(
        exactAlarmGranted,
        notificationGranted,
        batteryOptimizationsIgnored,
        autoStartSatisfied
    ).count { it }
    val animatedProgress by animateFloatAsState(
        targetValue = grantedCount / 4f,
        animationSpec = tween(durationMillis = 400),
        label = "permissionProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        IconChip(
            Icons.Rounded.ShieldMoon,
            size = 68.dp,
            radius = 22.dp
        )

        Text(
            text = "权限设置",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = Liquid.Ink
        )

        Text(
            text = "安卓会对后台闹钟做限制，完成下面 4 项授权，才能保证每天准时叫醒全宿舍。",
            fontSize = 14.sp,
            color = Liquid.InkSecondary,
            modifier = Modifier.padding(horizontal = 10.dp)
        )

        Spacer(modifier = Modifier.height(2.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            radius = 22.dp,
            elevated = false
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "授权进度",
                        fontWeight = FontWeight.SemiBold,
                        color = Liquid.Ink,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "$grantedCount / 4 已完成",
                        color = if (grantedCount == 4) Liquid.Success else Liquid.Accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = Liquid.Accent,
                    trackColor = Liquid.AccentSoft
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        PermissionCard(
            title = "精确闹钟",
            description = "允许在你设定的准确时间触发闹钟，而不是被系统顺延。",
            icon = Icons.Rounded.Alarm,
            isGranted = exactAlarmGranted,
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            }
        )

        PermissionCard(
            title = "通知权限",
            description = "响铃与倒计时提醒需要通过通知栏展示。点击可前往系统设置检查通知开关（部分机型应用内授权后仍需在系统中开启）。",
            icon = Icons.Rounded.NotificationsActive,
            isGranted = notificationGranted,
            forceClickable = true,
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    openNotificationSettings(context)
                }
            }
        )

        PermissionCard(
            title = "后台运行",
            description = "加入省电白名单，防止锁屏后应用被系统杀掉。",
            icon = Icons.Rounded.BatterySaver,
            isGranted = batteryOptimizationsIgnored,
            onClick = {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
            }
        )

        PermissionCard(
            title = "自启动",
            description = "部分机型需在应用详情页手动开启，否则重启后闹钟可能失效。应用会在下次重启时自动验证是否生效。",
            icon = Icons.Rounded.PowerSettingsNew,
            isGranted = autoStartSatisfied,
            onClick = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                runCatching { context.startActivity(intent) }
                    .onSuccess { awaitingAutoStartReturn = true }
            }
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 进入应用只由用户主动点击触发；点击瞬间再实测一次，
        // 防止轮询间隙里权限刚被撤销而状态尚未刷新
        AccentButton(
            text = "进入应用",
            icon = Icons.Rounded.CheckCircle,
            enabled = allGranted,
            onClick = {
                refreshVerifiableStates()
                if (exactAlarmGranted && notificationGranted && batteryOptimizationsIgnored && autoStartSatisfied) {
                    onAllPermissionsGranted()
                }
            }
        )

        Text(
            text = "四项全部完成后点击「进入应用」进入。若日后关闭任一权限、或重启后检测到闹钟未自动恢复，将再次回到本页。",
            color = Liquid.InkSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(bottom = 28.dp)
        )
    }

    if (showAutoStartDialog) {
        AlertDialog(
            onDismissRequest = { showAutoStartDialog = false },
            icon = {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = Liquid.Accent)
            },
            title = {
                Text(text = "已开启自启动？", fontWeight = FontWeight.Bold, color = Liquid.Ink)
            },
            text = {
                Text(
                    text = "常见路径：应用详情 → 自启动（或 权限 → 自启动管理）。\n\n请仅在实际开启后选择「我已开启」；应用会在下次重启后自动验证，未通过会重新提醒。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Liquid.InkSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAutoStartDialog = false
                    // 自述持久化：本开机周期内不再重复询问；
                    // 重启后 BootReceiver 若正常运行，验证结果会直接覆盖自述
                    prefs.edit {
                        putBoolean(KEY_AUTOSTART_SELF_CONFIRMED, true)
                    }
                    autoStartSatisfied = true
                }) {
                    Text("我已开启", color = Liquid.Success, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutoStartDialog = false }) {
                    Text("还没开启", color = Liquid.Accent)
                }
            }
        )
    }
}

@Composable
fun PermissionCard(
    title: String,
    description: String,
    icon: ImageVector,
    isGranted: Boolean,
    forceClickable: Boolean = false,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        radius = 22.dp,
        elevated = false,
        onClick = if (isGranted && !forceClickable) null else onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconChip(
                icon,
                size = 42.dp,
                radius = 13.dp,
                background = if (isGranted) Liquid.SuccessSoft else Liquid.AccentSoft,
                tint = if (isGranted) Liquid.Success else Liquid.Accent
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    color = Liquid.Ink,
                    fontSize = 15.sp
                )
                Text(
                    text = description,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Liquid.InkSecondary
                )
            }

            StatusPill(
                text = if (isGranted) "已开启" else "去开启",
                done = isGranted,
                icon = if (isGranted) Icons.Rounded.CheckCircle else null
            )
        }
    }
}

fun hasExactAlarmPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }
    return true
}

fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    return true
}

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

/** 三项可程序化检测的权限是否全部就绪（自启动单独验证，不在此列）。 */
fun hasRequiredRuntimePermissions(context: Context): Boolean =
    hasExactAlarmPermission(context) &&
        hasNotificationPermission(context) &&
        isIgnoringBatteryOptimizations(context)

/** 打开应用的通知设置页。
 *  不走 RequestPermission 授权弹窗：MIUI/HyperOS 对被拒过一次的权限会静默
 *  拦截弹窗（点击无任何反应），设置页在所有机型上都可靠，与其余三张卡片
 *  「点卡片 → 跳设置」的行为保持一致。 */
fun openNotificationSettings(context: Context) {
    android.util.Log.i("EarlyBirdAlarm", "跳转系统通知设置页")
    val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(settingsIntent) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                )
            }
        }
}

/** 进入主界面的完整前置：三项可检测权限 + 自启动验证（结果验证/自述） */
fun hasAllAlarmPrerequisites(context: Context): Boolean =
    hasRequiredRuntimePermissions(context) && isAutoStartSatisfied(context)
