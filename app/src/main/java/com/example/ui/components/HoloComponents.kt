package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.GlassPanelElevated
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accentColor: Color = HoloCyan,
    borderAlpha: Float = 0.28f,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val baseModifier = modifier
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    GlassPanelElevated.copy(alpha = 0.88f),
                    GlassPanel.copy(alpha = 0.82f)
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    accentColor.copy(alpha = borderAlpha),
                    BorderSubtle.copy(alpha = 0.6f),
                    accentColor.copy(alpha = borderAlpha * 0.45f)
                )
            ),
            shape = shape
        )
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }

    Column(
        modifier = baseModifier.padding(14.dp),
        content = content
    )
}

@Composable
fun StatusPill(
    label: String,
    color: Color = StatusOnline,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun statusColorFor(status: String): Color = when {
    status.contains("ONLINE", true) || status.contains("ACTIVE", true) ||
        status.contains("VERIFIED", true) || status.equals("OK", true) ||
        status.contains("PASS", true) -> StatusOnline
    status.contains("OFFLINE", true) || status.contains("ALERT", true) ||
        status.contains("FAIL", true) || status.contains("ERROR", true) -> StatusOffline
    status.contains("WARN", true) || status.contains("STANDBY", true) ||
        status.contains("STOPPED", true) || status.contains("CONFIG", true) -> StatusWarning
    else -> HoloCyan
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    accent: Color = HoloCyan,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    letterSpacing = 1.2.sp
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun ModuleTopBar(
    code: String,
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    accent: Color = HoloCyan,
    actions: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("module_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Modules",
                tint = accent
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "MOD $code",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        actions?.invoke()
    }
}

@Composable
fun HologramGauge(
    label: String,
    valueText: String,
    subText: String,
    fraction: Float,
    color: Color,
    size: Dp = 86.dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val stroke = 7.dp.toPx()
                val inset = stroke / 2f + 2.dp.toPx()
                val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
                drawArc(
                    color = BorderSubtle.copy(alpha = 0.7f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(color.copy(alpha = 0.6f), color, HoloBlue)),
                    startAngle = 135f,
                    sweepAngle = 270f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
        Text(
            text = subText,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HologramCoreOrb(
    isProcessing: Boolean,
    size: Dp = 152.dp,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "holo_orb")
    val spinFast by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isProcessing) 2600 else 9500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_fast"
    )
    val spinReverse by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isProcessing) 3600 else 13000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_reverse"
    )
    val pulse by infinite.animateFloat(
        initialValue = if (isProcessing) 0.85f else 0.92f,
        targetValue = if (isProcessing) 1.15f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isProcessing) 600 else 2200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.minDimension / 2f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isProcessing) HoloCrimson else HoloCyan).copy(alpha = 0.28f),
                        HoloBlue.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = r * pulse.coerceAtMost(1.1f)
                ),
                radius = r,
                center = c
            )

            // Outer segmented HUD ring
            rotate(spinFast, c) {
                val outerR = r * 0.88f
                val tl = Offset(c.x - outerR, c.y - outerR)
                val sz = Size(outerR * 2, outerR * 2)
                for (i in 0 until 4) {
                    drawArc(
                        color = if (i % 2 == 0) HoloCyan.copy(alpha = 0.85f) else HoloBlue.copy(alpha = 0.55f),
                        startAngle = i * 90f + 12f,
                        sweepAngle = 56f,
                        useCenter = false,
                        topLeft = tl,
                        size = sz,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Counter-rotating crimson/cyan inner telemetry ring
            rotate(spinReverse, c) {
                val innerR = r * 0.68f
                val tl = Offset(c.x - innerR, c.y - innerR)
                val sz = Size(innerR * 2, innerR * 2)
                for (i in 0 until 6) {
                    drawArc(
                        color = if (i % 3 == 0) HoloCrimson.copy(alpha = if (isProcessing) 0.95f else 0.6f) else HoloCyan.copy(alpha = 0.35f),
                        startAngle = i * 60f + 6f,
                        sweepAngle = 32f,
                        useCenter = false,
                        topLeft = tl,
                        size = sz,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Orbiting neural nodes
            for (k in 0 until 6) {
                val angle = ((spinFast * 1.2f) + k * 60f) * (PI / 180.0)
                val orbitR = r * 0.52f
                val p = Offset(
                    c.x + (cos(angle) * orbitR).toFloat(),
                    c.y + (sin(angle) * orbitR).toFloat()
                )
                drawCircle(
                    color = if (k % 2 == 0) HoloCyan else HoloCrimsonSoftColor,
                    radius = if (isProcessing) 3.2.dp.toPx() else 2.2.dp.toPx(),
                    center = p
                )
            }

            // Core glass sphere
            val coreR = r * 0.33f * pulse.coerceIn(0.86f, 1.1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isProcessing) 0.95f else 0.72f),
                        if (isProcessing) HoloCrimson else HoloCyan,
                        HoloBlue.copy(alpha = 0.85f),
                        VoidBlack
                    ),
                    center = c,
                    radius = coreR
                ),
                radius = coreR,
                center = c
            )
            drawCircle(
                color = (if (isProcessing) HoloCrimson else HoloCyan).copy(alpha = 0.9f),
                radius = coreR,
                center = c,
                style = Stroke(1.5.dp.toPx())
            )
        }
    }
}

private val HoloCrimsonSoftColor = Color(0xFFFF5277)

@Composable
fun QuickActionChip(
    label: String,
    icon: ImageVector,
    accent: Color = HoloCyan,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = GlassPanelElevated.copy(alpha = 0.9f),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}
