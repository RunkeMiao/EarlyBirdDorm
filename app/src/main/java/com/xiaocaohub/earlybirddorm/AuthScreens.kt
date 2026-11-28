
package com.xiaocaohub.earlybirddorm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaocaohub.earlybirddorm.ui.glass.AccentButton
import com.xiaocaohub.earlybirddorm.ui.glass.GlassCard
import com.xiaocaohub.earlybirddorm.ui.glass.IconChip
import com.xiaocaohub.earlybirddorm.ui.glass.Liquid
import kotlinx.coroutines.launch

// 登录/注册页：账号体系入口。凭据校验走 Backend.api（当前本地实现），
// 接后端后无缝切换；登录态持久化在 SharedPreferences，重启保持
@Composable
fun LoginScreen(
    onLoggedIn: () -> Unit,
    onClose: (() -> Unit)? = null
) {
    if (onClose != null) BackHandler(onBack = onClose)
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = remember { UserRepository.getInstance(context) }
    val scope = rememberCoroutineScope()

    var isRegister by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun submit() {
        if (loading) return
        error = null
        if (username.isBlank() || password.isBlank()) {
            error = "请输入用户名和密码"
            return
        }
        if (isRegister && nickname.isBlank()) {
            error = "请填写昵称，方便舍友识别你"
            return
        }
        if (isRegister && password != password2) {
            error = "两次输入的密码不一致"
            return
        }
        loading = true
        scope.launch {
            val result = if (isRegister) {
                repository.register(username, nickname, password)
            } else {
                repository.login(username, password)
            }
            loading = false
            when (result) {
                is ApiResult.Ok -> onLoggedIn()
                is ApiResult.Err -> error = result.message
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(56.dp))
        IconChip(Icons.Rounded.Person, size = 68.dp, radius = 22.dp)
        Text(
            text = "早八连坐",
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = Liquid.Ink
        )
        Text(
            text = if (isRegister) "注册账号，和舍友一起起床" else "登录后加入宿舍，开始连坐叫醒",
            fontSize = 14.sp,
            color = Liquid.InkSecondary
        )
        Spacer(Modifier.height(6.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            radius = 22.dp,
            elevated = false
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AuthField(
                    value = username,
                    onValueChange = { username = it },
                    label = "用户名",
                    enabled = !loading
                )
                if (isRegister) {
                    AuthField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = "昵称（舍友看到的名字）",
                        enabled = !loading
                    )
                }
                AuthField(
                    value = password,
                    onValueChange = { password = it },
                    label = "密码",
                    isPassword = true,
                    enabled = !loading,
                    imeAction = if (isRegister) ImeAction.Next else ImeAction.Done,
                    onImeAction = if (isRegister) null else ::submit
                )
                if (isRegister) {
                    AuthField(
                        value = password2,
                        onValueChange = { password2 = it },
                        label = "确认密码",
                        isPassword = true,
                        enabled = !loading,
                        imeAction = ImeAction.Done,
                        onImeAction = ::submit
                    )
                }
            }
        }

        error?.let {
            Text(text = it, color = Liquid.AccentDeep, fontSize = 13.sp)
        }

        AccentButton(
            text = if (loading) "请稍候…" else if (isRegister) "注册并进入" else "登录",
            icon = Icons.Rounded.Person,
            enabled = !loading,
            onClick = ::submit
        )

        TextButton(enabled = !loading, onClick = {
            isRegister = !isRegister
            error = null
        }) {
            Text(
                text = if (isRegister) "已有账号？去登录" else "没有账号？去注册",
                color = Liquid.Accent,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (onClose != null) {
            TextButton(enabled = !loading, onClick = onClose) {
                Text(
                    text = "暂不登录，先用个人闹钟",
                    color = Liquid.InkSecondary,
                    fontSize = 13.sp
                )
            }
        }

        Text(
            text = "账号用于在宿舍中标识你的确认身份；登录后数据会与服务端同步，可跨设备使用。",
            color = Liquid.InkSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(bottom = 28.dp)
        )
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null
) {
    var passwordVisible by remember(label) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
            onDone = { onImeAction?.invoke() }
        ),
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = { passwordVisible = !passwordVisible }, enabled = enabled) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                        tint = Liquid.InkSecondary
                    )
                }
            }
        } else null,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Liquid.Accent,
            unfocusedBorderColor = Liquid.InkSecondary.copy(alpha = 0.4f),
            focusedLabelColor = Liquid.Accent,
            unfocusedLabelColor = Liquid.InkSecondary,
            focusedTextColor = Liquid.Ink,
            unfocusedTextColor = Liquid.Ink,
            cursorColor = Liquid.Accent
        )
    )
}
