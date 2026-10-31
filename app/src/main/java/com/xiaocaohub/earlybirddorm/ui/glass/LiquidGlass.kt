package com.xiaocaohub.earlybirddorm.ui.glass

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 液态玻璃设计系统 v2，色板对齐主应用的暖橙 + 森林绿体系。
 *
 * 画布：暖纸灰渐变 + 预模糊光斑（API31+ 真正 RenderEffect 模糊，低版本径向叠加已足够柔和）。
 * 玻璃：半透明渐变填充 + 发丝渐变描边 + 顶部镜面高光 + 双层环境阴影。
 * 组件：GlassCard / AccentButton / GlassPillButton / StatusPill / IconChip / SectionHeader。
 */
object Liquid {
    // 画布（对齐主应用 Paper 色）
    val CanvasTop = Color(0xFFF6F4EF)
    val CanvasBottom = Color(0xFFEDE9E2)

    // 墨色（对齐主应用 Ink / Muted）
    val Ink = Color(0xFF17231F)
    val InkSecondary = Color(0xFF7C8580)

    // 强调：主应用暖橙
    val Accent = Color(0xFFF47A4B)
    val AccentDeep = Color(0xFFD9623A)
    val AccentSoft = Color(0xFFFFE7DC)

    // 状态（对齐主应用 Green / Forest）
    val Success = Color(0xFF36795D)
    val SuccessSoft = Color(0xFFDCEBE2)
    val Warning = Color(0xFFB87618)
    val WarningSoft = Color(0xFFFFF1DF)

    // 玻璃材质
    val GlassFillTop = Color.White.copy(alpha = 0.70f)
    val GlassFillBottom = Color.White.copy(alpha = 0.42f)
    val GlassStrokeTop = Color.White.copy(alpha = 0.95f)
    val GlassStrokeBottom = Color.White.copy(alpha = 0.28f)

    // 光斑（晨曦暖色为主）
    val BlobBlue = Color(0xFFF47A4B)
    val BlobCyan = Color(0xFF8BC9A5)
    val BlobViolet = Color(0xFFB8A6E0)
    val BlobDawn = Color(0xFFFFC98A)

    // Brush 只建一次，避免每次 get() 都分配
    val CanvasBrush: Brush = Brush.verticalGradient(listOf(CanvasTop, CanvasBottom))

    val GlassFill: Brush = Brush.verticalGradient(listOf(GlassFillTop, GlassFillBottom))

    val GlassStroke: Brush = Brush.verticalGradient(listOf(GlassStrokeTop, GlassStrokeBottom))

    val AccentGradient: Brush = Brush.linearGradient(
        colors = listOf(Accent, AccentDeep),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
    )

    val GlassHighlight: Brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.60f),
        0.035f to Color.Transparent,
        1f to Color.Transparent
    )
}

// region 背景

/** 全屏液态背景：渐变画布 + 预模糊光斑层。 */
@Composable
fun LiquidCanvas(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Liquid.CanvasBrush)
    ) {
        val blobLayer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.graphicsLayer {
                renderEffect = RenderEffect
                    .createBlurEffect(48f, 48f, Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            }
        } else {
            Modifier
        }
        Canvas(modifier = Modifier.fillMaxSize().then(blobLayer)) {
            drawSoftBlob(
                center = Offset(size.width * 0.90f, size.height * 0.05f),
                radius = size.width * 0.60f,
                color = Liquid.BlobBlue,
                maxAlpha = 0.22f
            )
            drawSoftBlob(
                center = Offset(size.width * 0.50f, -size.height * 0.02f),
                radius = size.width * 0.45f,
                color = Liquid.BlobDawn,
                maxAlpha = 0.16f
            )
            drawSoftBlob(
                center = Offset(size.width * 0.02f, size.height * 0.70f),
                radius = size.width * 0.65f,
                color = Liquid.BlobCyan,
                maxAlpha = 0.16f
            )
            drawSoftBlob(
                center = Offset(size.width * 0.80f, size.height * 0.93f),
                radius = size.width * 0.52f,
                color = Liquid.BlobViolet,
                maxAlpha = 0.14f
            )
        }
    }
}

private fun DrawScope.drawSoftBlob(
    center: Offset,
    radius: Float,
    color: Color,
    maxAlpha: Float
) {
    // 径向渐变一次画完：原来 14 层同心圆 ×4 个光斑 = 56 次 drawCircle，
    // 权限页每帧重绘开销大；渐变只有 1 次绘制，视觉衰减曲线等价
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = maxAlpha),
                color.copy(alpha = maxAlpha * 0.35f),
                color.copy(alpha = 0f)
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

// endregion

// region 玻璃卡

/**
 * 磨砂玻璃卡片。
 * 双层阴影：低层 accent 环境光晕 + 高层柔和落影；渐变描边 + 顶部镜面高光条。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    elevated: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Liquid.GlassFill)
            .border(width = 1.dp, brush = Liquid.GlassStroke, shape = shape)
            .then(clickableModifier)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Liquid.GlassHighlight)
        )
        Column(content = content)
    }
}

// endregion

// region 按钮

/** 主操作：暖橙渐变胶囊按钮，启用时带同色光晕。 */
@Composable
fun AccentButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 54.dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (enabled) Modifier.background(Liquid.AccentGradient)
                else Modifier.background(Liquid.AccentSoft)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .height(height)
            .fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) Color.White else Liquid.Accent.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = if (enabled) Color.White else Liquid.Accent.copy(alpha = 0.45f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** 次操作：玻璃胶囊按钮（浅底描边）。 */
@Composable
fun GlassPillButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = Liquid.Accent,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(height / 2)
    val contentTint = if (enabled) tint else tint.copy(alpha = 0.35f)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.White.copy(alpha = if (enabled) 0.66f else 0.40f))
            .border(1.dp, Liquid.GlassStroke, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .height(height)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentTint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentTint,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// endregion

// region 小组件

/** 圆形玻璃步进按钮（闹钟调时用）。 */
@Composable
fun CircleStepButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.70f))
            .border(1.dp, Liquid.GlassStroke, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Liquid.Accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** 状态胶囊：已开启 / 未确认等。 */
@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    done: Boolean = true,
    icon: ImageVector? = null
) {
    val bg = if (done) Liquid.SuccessSoft else Liquid.Accent
    val fg = if (done) Liquid.Success else Color.White
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                color = fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** 图标芯片：着色圆角方块。 */
@Composable
fun IconChip(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    radius: Dp = 14.dp,
    background: Color = Liquid.AccentSoft,
    tint: Color = Liquid.Accent
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

/** 区块标题：主标题 + 可选右侧操作。 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Liquid.Ink
            )
            if (caption != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = caption,
                    fontSize = 12.sp,
                    color = Liquid.InkSecondary
                )
            }
        }
        trailing()
    }
}

// endregion
