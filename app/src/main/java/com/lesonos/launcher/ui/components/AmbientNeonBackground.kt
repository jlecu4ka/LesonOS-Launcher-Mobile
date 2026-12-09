package com.lesonos.launcher.ui.components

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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

private class Particle(
    var xFrac: Float,
    var yFrac: Float,
    val radius: Float,
    val vy: Float,
    val vx: Float,
    val colorIndex: Int
)

@Composable
fun AmbientNeonBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalLesonPalette.current
    val inf = rememberInfiniteTransition(label = "orbs")

    val orbADriftX by inf.animateFloat(
        initialValue = -0.05f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(tween(13000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orbAx"
    )
    val orbADriftY by inf.animateFloat(
        initialValue = -0.04f,
        targetValue = 0.06f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orbAy"
    )
    val orbBDriftX by inf.animateFloat(
        initialValue = 0.06f,
        targetValue = -0.07f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orbBx"
    )
    val orbBDriftY by inf.animateFloat(
        initialValue = 0.05f,
        targetValue = -0.05f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse),
        label = "orbBy"
    )

    val particles = remember(palette.season) {
        if (palette.particleColors.isEmpty()) emptyList()
        else List(38) {
            Particle(
                xFrac = Random.nextFloat(),
                yFrac = Random.nextFloat(),
                radius = 2.2f + Random.nextFloat() * 3.8f,
                vy = 0.0014f + Random.nextFloat() * 0.0026f,
                vx = (Random.nextFloat() - 0.5f) * 0.0012f,
                colorIndex = Random.nextInt(palette.particleColors.size)
            )
        }
    }

    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(particles.size) {
        if (particles.isNotEmpty()) {
            while (true) {
                delay(33L) // ~30 FPS GPU-light seasonal particles
                for (p in particles) {
                    p.yFrac += p.vy
                    p.xFrac += p.vx + sin(p.yFrac * 18.0).toFloat() * 0.0005f
                    if (p.yFrac > 1.03f) {
                        p.yFrac = -0.03f
                        p.xFrac = Random.nextFloat()
                    }
                    if (p.xFrac > 1.03f) p.xFrac = -0.02f
                    if (p.xFrac < -0.03f) p.xFrac = 1.02f
                }
                tick++
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        // Background grid + floating orbs
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Subtle 42dp grid lines matching leson-os.online
            val step = 42.dp.toPx()
            val gridColor = Color(0x06FFFFFF)
            var gx = 0f
            while (gx < w) {
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                gx += step
            }
            var gy = 0f
            while (gy < h) {
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                gy += step
            }

            // Floating Orb A (primary neon top-left)
            val orbACenter = Offset(w * (0.14f + orbADriftX), h * (0.10f + orbADriftY))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.primary.copy(alpha = 0.24f), Color.Transparent),
                    center = orbACenter,
                    radius = w * 0.72f
                ),
                center = orbACenter,
                radius = w * 0.72f
            )

            // Floating Orb B (accent-2 bottom-right)
            val orbBCenter = Offset(w * (0.88f + orbBDriftX), h * (0.88f + orbBDriftY))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accent2.copy(alpha = 0.22f), Color.Transparent),
                    center = orbBCenter,
                    radius = w * 0.78f
                ),
                center = orbBCenter,
                radius = w * 0.78f
            )
        }

        // Foreground app content
        content()

        // Non-interactive seasonal particles overlay (snow/petals/leaves)
        if (particles.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frame = tick // subscribe to 30fps tick
                if (frame >= 0L) {
                    val w = size.width
                    val h = size.height
                    for (p in particles) {
                        val color = palette.particleColors[p.colorIndex % palette.particleColors.size]
                        drawCircle(
                            color = color.copy(alpha = 0.56f),
                            radius = p.radius,
                            center = Offset(p.xFrac * w, p.yFrac * h)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (highlighted) {
        Brush.linearGradient(
            listOf(
                palette.primary.copy(alpha = 0.16f),
                palette.card
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color(0xD816161C),
                Color(0xC80F0F14)
            )
        )
    }
    val borderColor = if (highlighted) palette.primary else palette.border

    Column(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun NeonPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val palette = LocalLesonPalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.primary,
            contentColor = Color.Black,
            disabledContainerColor = palette.primary.copy(alpha = 0.4f),
            disabledContentColor = Color.Black.copy(alpha = 0.6f)
        ),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 13.dp)
    ) {
        Text(
            text = text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            letterSpacing = 0.6.sp
        )
    }
}

@Composable
fun NeonSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentBorder: Boolean = false,
    enabled: Boolean = true
) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.glass)
            .border(1.dp, if (accentBorder) palette.borderPrimary else palette.border, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) palette.text else palette.textMute,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

@Composable
fun StatusDot(online: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalLesonPalette.current
    val inf = rememberInfiniteTransition(label = "pulse")
    val alpha by inf.animateFloat(
        initialValue = 1f,
        targetValue = if (online) 0.4f else 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "dotAlpha"
    )
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background((if (online) palette.success else palette.textMute).copy(alpha = alpha))
    )
}

@Composable
fun BadgePill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}
