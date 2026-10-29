
package com.xiaocaohub.earlybirddorm

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.xiaocaohub.earlybirddorm.ui.glass.AccentButton
import com.xiaocaohub.earlybirddorm.ui.glass.GlassCard
import com.xiaocaohub.earlybirddorm.ui.glass.GlassPillButton
import com.xiaocaohub.earlybirddorm.ui.glass.IconChip
import com.xiaocaohub.earlybirddorm.ui.glass.Liquid
import com.xiaocaohub.earlybirddorm.ui.glass.StatusPill

class AlarmTestActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            Toast.makeText(
                this,
                if (granted) "通知权限已允许"
                else "通知权限未允许，响铃声音仍可尝试播放",
                Toast.LENGTH_LONG
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestNotificationPermissionIfNeeded()

        setContent {
            EarlyBirdTheme {
                AlarmTestScreen(
                    onSchedule = {
                        if (!AlarmScheduler.canScheduleExact(this)) {
                            AlarmScheduler.openExactAlarmSettings(this)

                            Toast.makeText(
                                this,
                                "请允许设置闹钟和提醒，然后返回页面再次点击测试",
                                Toast.LENGTH_LONG
                            ).show()

                            false
                        } else {
                            val success =
                                AlarmScheduler.scheduleTestAlarm(this)

                            Toast.makeText(
                                this,
                                if (success) "已安排约 1 分钟后的测试闹钟"
                                else "闹钟注册失败，请检查权限",
                                Toast.LENGTH_LONG
                            ).show()

                            success
                        }
                    },
                    onCancel = {
                        AlarmScheduler.cancelTestAlarm(this)

                        Toast.makeText(
                            this,
                            "已取消待触发的测试闹钟",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    exactPermission = {
                        AlarmScheduler.canScheduleExact(this)
                    }
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            val permission = Manifest.permission.POST_NOTIFICATIONS

            if (
                ContextCompat.checkSelfPermission(
                    this,
                    permission
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(permission)
            }
        }
    }
}

@Composable
private fun AlarmTestScreen(
    onSchedule: () -> Boolean,
    onCancel: () -> Unit,
    exactPermission: () -> Boolean
) {
    var permissionGranted by remember {
        mutableStateOf(exactPermission())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "系统闹钟测试",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = Liquid.Ink
            )
            Text(
                "验证系统定时、锁屏响铃和停止操作。",
                color = Liquid.InkSecondary
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            radius = 28.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        IconChip(
                            Icons.Rounded.Alarm,
                            background = if (permissionGranted) Liquid.SuccessSoft
                            else Liquid.AccentSoft,
                            tint = if (permissionGranted) Liquid.Success
                            else Liquid.Accent
                        )
                        Column {
                            Text(
                                "精确闹钟权限",
                                fontWeight = FontWeight.SemiBold,
                                color = Liquid.Ink
                            )
                            Text(
                                if (permissionGranted) "已允许设置精确闹钟"
                                else "尚未获得精确闹钟权限",
                                color = Liquid.InkSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    StatusPill(
                        text = if (permissionGranted) "正常" else "缺失",
                        done = permissionGranted
                    )
                }

                GlassPillButton(
                    text = "刷新权限状态",
                    icon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        permissionGranted = exactPermission()
                    }
                )
            }
        }

        AccentButton(
            text = "安排 1 分钟后响铃",
            icon = Icons.Rounded.Alarm,
            onClick = {
                onSchedule()
                permissionGranted = exactPermission()
            }
        )

        GlassPillButton(
            text = "取消待触发闹钟",
            tint = Liquid.InkSecondary,
            modifier = Modifier.fillMaxWidth(),
            onClick = onCancel
        )

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            radius = 22.dp,
            elevated = false
        ) {
            Row(
                modifier = Modifier.padding(15.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    tint = Liquid.Accent,
                    modifier = Modifier.size(16.dp)
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "安排成功后可退出本页并锁定屏幕。触发时会启动响铃服务并持续播放默认闹钟声音。",
                        color = Liquid.Ink,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Text(
                        "注意：强制停止应用、关闭设备、厂商省电限制或设备静音等情况，可能影响测试结果。",
                        color = Liquid.InkSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}
