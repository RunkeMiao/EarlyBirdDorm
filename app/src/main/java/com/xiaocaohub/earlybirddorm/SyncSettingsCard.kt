
package com.xiaocaohub.earlybirddorm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaocaohub.earlybirddorm.ui.glass.AccentButton
import com.xiaocaohub.earlybirddorm.ui.glass.GlassCard
import com.xiaocaohub.earlybirddorm.ui.glass.Liquid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 联机（后端测试）设置卡：登录页与宿舍页共用——
// 未登录时也要能改服务器地址（否则新环境第一步就卡死）
@Composable
fun SyncSettingsCard(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var syncEnabled by remember { mutableStateOf(Backend.isRemote) }
    var serverUrl by remember { mutableStateOf(Backend.serverUrl) }
    var syncStatus by remember { mutableStateOf<String?>(null) }

    GlassCard(modifier = modifier.fillMaxWidth(), radius = 22.dp, elevated = false) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("联机（后端）", fontWeight = FontWeight.SemiBold, color = Liquid.Ink, fontSize = 15.sp)
                    Text("开启后账号与宿舍走服务器，舍友可跨设备加入", color = Liquid.InkSecondary, fontSize = 12.sp)
                }
                Switch(
                    checked = syncEnabled,
                    onCheckedChange = { enabled ->
                        syncEnabled = enabled
                        scope.launch {
                            Backend.syncEnabled = enabled
                            Backend.rebuild()
                            syncStatus = if (enabled) {
                                val ok = withContext(Dispatchers.IO) {
                                    RemoteApi.ping(Backend.serverUrl)
                                }
                                if (ok) "已连接服务器，请登录或注册以同步账号"
                                else "无法连接服务器，请检查地址与是否同一 WiFi"
                            } else {
                                "已切回单机模式"
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Liquid.Accent,
                        checkedThumbColor = Color.White
                    )
                )
            }
            if (syncEnabled) {
                DormTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = "服务器地址",
                    dark = false
                )
                AccentButton(
                    text = "保存地址并重连",
                    onClick = {
                        scope.launch {
                            Backend.serverUrl = serverUrl
                            Backend.rebuild()
                            val ok = withContext(Dispatchers.IO) {
                                RemoteApi.ping(serverUrl)
                            }
                            syncStatus = if (ok) "连接成功" else "连接失败，请检查地址与是否同一 WiFi"
                        }
                    }
                )
            }
            syncStatus?.let { status ->
                val good = status.contains("成功") || status.contains("已连接") || status.contains("已切回")
                Text(
                    text = status,
                    color = if (good) Liquid.Success else Liquid.AccentDeep,
                    fontSize = 12.sp
                )
            }
            Text(
                text = "地址示例：http://192.168.183.212:8787（虚拟机 IP）。" +
                    "数据保存在服务器；离线数据留在本机不删除。",
                color = Liquid.InkSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
