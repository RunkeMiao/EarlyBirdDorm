package com.xiaocaohub.earlybirddorm

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xiaocaohub.earlybirddorm.ui.glass.AccentButton
import com.xiaocaohub.earlybirddorm.ui.glass.GlassCard
import com.xiaocaohub.earlybirddorm.ui.glass.IconChip
import com.xiaocaohub.earlybirddorm.ui.glass.Liquid
import com.xiaocaohub.earlybirddorm.ui.glass.StatusPill

@Composable
fun PermissionPromptScreen(
    onAllPermissionsGranted: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var exactAlarmGranted by remember { mutableStateOf(hasExactAlarmPermission(context)) }
    var notificationGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var batteryOptimizationsIgnored by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var autoStartConfirmed by remember { mutableStateOf(false) }

    val allGranted = exactAlarmGranted && notificationGranted && batteryOptimizationsIgnored && autoStartConfirmed

    // 监听生命周期，从设置返回时自动刷新权限状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAlarmGranted = hasExactAlarmPermission(context)
                notificationGranted = hasNotificationPermission(context)
                batteryOptimizationsIgnored = isIgnoringBatteryOptimizations(context)
                if (exactAlarmGranted && notificationGranted && batteryOptimizationsIgnored && autoStartConfirmed) {
                    onAllPermissionsGranted()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationGranted = granted
    }

    if (allGranted) {
        LaunchedEffect(Unit) {
            onAllPermissionsGranted()
        }
        return
    }

    val grantedCount = listOf(
        exactAlarmGranted,
        notificationGranted,
        batteryOptimizationsIgnored,
        autoStartConfirmed
    ).count { it }
    val animatedProgress by animateFloatAsState(
        targetValue = grantedCount / 4f,
        animationSpec = tween(durationMillis = 400),
        label = "permissionProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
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
            description = "响铃与倒计时提醒需要通过通知栏展示。",
            icon = Icons.Rounded.NotificationsActive,
            isGranted = notificationGranted,
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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
            description = "请在系统设置的应用详情页开启「自启动」，部分机型可省电限制。",
            icon = Icons.Rounded.PowerSettingsNew,
            isGranted = autoStartConfirmed,
            onClick = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
                autoStartConfirmed = true
            }
        )

        Spacer(modifier = Modifier.height(4.dp))

        AccentButton(
            text = "进入应用",
            icon = Icons.Rounded.CheckCircle,
            enabled = allGranted,
            onClick = onAllPermissionsGranted
        )

        Text(
            text = "授权完成后不会再重复弹出本页面，可放心设置。",
            color = Liquid.InkSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 28.dp)
        )
    }
}

@Composable
fun PermissionCard(
    title: String,
    description: String,
    icon: ImageVector,
    isGranted: Boolean,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        radius = 22.dp,
        elevated = false,
        onClick = if (isGranted) null else onClick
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
