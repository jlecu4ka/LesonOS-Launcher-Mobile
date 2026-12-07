package com.lesonos.launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class VoxelWaveDirection { RIGHT, LEFT, DOWN }

data class VoxelTransitionRequest(
    val id: Long,
    val direction: VoxelWaveDirection,
    val onMidpoint: () -> Unit
)

/**
 * Exact Jetpack Compose Canvas port of MINECRAFT VOXEL-DITHER WAVE TRANSITION v2
 * from https://leson-os.online/input_nav.js (`playMcVoxelTransition`).
 */
@Composable
fun McVoxelTransitionOverlay(
    request: VoxelTransitionRequest?,
    onFinished: () -> Unit
) {
    if (request == null) return

    val palette = LocalLesonPalette.current
    val density = LocalDensity.current
    val seed = remember(request.id) { Random.nextFloat() * 10f }

    val tInMs = 260f
    val tHoldMs = 120f
    val tOutMs = 360f
    val totalMs = tInMs + tHoldMs + tOutMs

    var elapsedMs by remember(request.id) { mutableLongStateOf(0L) }

    LaunchedEffect(request.id) {
        var startNanos = 0L
        var switched = false
        while (true) {
            val frameNanos = withFrameNanos { it }
            if (startNanos == 0L) startNanos = frameNanos
            val dt = (frameNanos - startNanos) / 1_000_000L
            elapsedMs = dt

            if (!switched && dt >= tInMs.toLong()) {
                switched = true
                request.onMidpoint()
            }
            if (dt >= totalMs.toLong()) {
                if (!switched) {
                    switched = true
                    request.onMidpoint()
                }
                onFinished()
                break
            }
        }
    }

    val dt = elapsedMs.toFloat()
    val phase = when {
        dt < tInMs -> 0 // IN
        dt < tInMs + tHoldMs -> 1 // HOLD
        else -> 2 // OUT
    }
    val prog = when (phase) {
        0 -> (dt / tInMs).coerceIn(0f, 1f)
        1 -> 1f
        else -> (1f - (dt - tInMs - tHoldMs) / tOutMs).coerceIn(0f, 1f)
    }

    // Center brand cube alpha peaks during hold
    val brandAlpha = when (phase) {
        0 -> ((prog - 0.52f) / 0.48f).coerceIn(0f, 1f)
        1 -> 1f
        else -> ((prog - 0.35f) / 0.65f).coerceIn(0f, 1f)
    }

    val cellPx = with(density) { 30.dp.toPx() }
    val primary = palette.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Click lock while curtain animates, just like pointer-events:all on site
            .pointerInput(request.id) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cell = if (w > 1800f) cellPx * 1.2f else cellPx
            val cols = ceil(w / cell).toInt().coerceAtLeast(1)
            val rows = ceil(h / cell).toInt().coerceAtLeast(1)
            val p3 = cell / 3f

            val obsidian = Color(0xFF0B0E17)
            val slate = Color(0xFF0E1320)
            val topHighlight = Color(0x07FFFFFF)

            for (r in 0 until rows) {
                val ny = r.toFloat() / max(1, rows - 1)
                val y = r * cell
                for (c in 0 until cols) {
                    val nx = c.toFloat() / max(1, cols - 1)
                    val x = c * cell
                    val axis = when (request.direction) {
                        VoxelWaveDirection.LEFT -> 1f - nx
                        VoxelWaveDirection.DOWN -> ny
                        VoxelWaveDirection.RIGHT -> nx
                    }
                    val rippleAxis = if (request.direction == VoxelWaveDirection.DOWN) nx else ny
                    val ripple = sin(rippleAxis * 6.0 + seed).toFloat() * 0.12f
                    val rawHash = sin(c * 12.9898 + r * 78.233) * 43758.5453
                    val frac = ((rawHash % 1.0) + 1.0) % 1.0
                    val jitter = frac.toFloat() * 0.14f
                    val off = (axis * 0.74f + ripple + jitter).coerceIn(0f, 1f)

                    val v = when (phase) {
                        1 -> 1.0f
                        0 -> (prog * 1.75f - off * 0.75f).coerceIn(0f, 1f)
                        else -> (prog * 1.75f - (1f - off) * 0.75f).coerceIn(0f, 1f)
                    }
                    if (v <= 0.04f) continue

                    when {
                        v > 0.82f -> {
                            drawRect(obsidian, Offset(x, y), Size(cell + 1f, cell + 1f))
                            drawRect(topHighlight, Offset(x, y), Size(cell, 1.5f))
                        }
                        v > 0.52f -> {
                            drawRect(slate, Offset(x, y), Size(cell + 1f, cell + 1f))
                            val k = p3 * 0.85f
                            val col = primary.copy(alpha = 0.42f)
                            drawRect(col, Offset(x, y), Size(k, k))
                            drawRect(col, Offset(x + cell - k, y + cell - k), Size(k, k))
                        }
                        v > 0.25f -> {
                            val col = primary.copy(alpha = 0.55f)
                            drawRect(col, Offset(x + p3, y + 3f), Size(p3, (cell - 6f).coerceAtLeast(2f)))
                            drawRect(col, Offset(x + 3f, y + p3), Size((cell - 6f).coerceAtLeast(2f), p3))
                        }
                        else -> {
                            val sz = max(4f, cell * v * 0.85f)
                            drawRect(
                                primary.copy(alpha = 0.45f),
                                Offset(x + (cell - sz) / 2f, y + (cell - sz) / 2f),
                                Size(sz, sz)
                            )
                        }
                    }
                }
            }

            if (brandAlpha > 0.02f) {
                drawCenterVoxelBrand(
                    cx = w / 2f,
                    cy = h / 2f,
                    primary = primary,
                    alpha = brandAlpha
                )
            }
        }
    }
}

private fun DrawScope.drawCenterVoxelBrand(
    cx: Float,
    cy: Float,
    primary: Color,
    alpha: Float
) {
    val s = min(size.width, size.height).let { if (it > 1400f) 42.dp.toPx() else 32.dp.toPx() }
    val cubeY = cy - 18.dp.toPx()

    // Subtle radial glow behind isometric cube
    drawCircle(
        color = primary.copy(alpha = 0.22f * alpha),
        radius = s * 1.9f,
        center = Offset(cx, cubeY)
    )

    // Top face
    val topFace = Path().apply {
        moveTo(cx, cubeY - s)
        lineTo(cx + s * 0.88f, cubeY - s * 0.48f)
        lineTo(cx, cubeY)
        lineTo(cx - s * 0.88f, cubeY - s * 0.48f)
        close()
    }
    drawPath(topFace, color = primary.copy(alpha = alpha))

    // Left face
    val leftFace = Path().apply {
        moveTo(cx - s * 0.88f, cubeY - s * 0.48f)
        lineTo(cx, cubeY)
        lineTo(cx, cubeY + s)
        lineTo(cx - s * 0.88f, cubeY + s * 0.52f)
        close()
    }
    drawPath(leftFace, color = Color(0xFF182032).copy(alpha = alpha))

    // Right face
    val rightFace = Path().apply {
        moveTo(cx + s * 0.88f, cubeY - s * 0.48f)
        lineTo(cx, cubeY)
        lineTo(cx, cubeY + s)
        lineTo(cx + s * 0.88f, cubeY + s * 0.52f)
        close()
    }
    drawPath(rightFace, color = Color(0xFF0E1320).copy(alpha = alpha))

    // Neon wireframe edges
    val outline = Path().apply {
        moveTo(cx, cubeY - s)
        lineTo(cx + s * 0.88f, cubeY - s * 0.48f)
        lineTo(cx + s * 0.88f, cubeY + s * 0.52f)
        lineTo(cx, cubeY + s)
        lineTo(cx - s * 0.88f, cubeY + s * 0.52f)
        lineTo(cx - s * 0.88f, cubeY - s * 0.48f)
        close()
        moveTo(cx - s * 0.88f, cubeY - s * 0.48f)
        lineTo(cx, cubeY)
        lineTo(cx + s * 0.88f, cubeY - s * 0.48f)
        moveTo(cx, cubeY)
        lineTo(cx, cubeY + s)
    }
    drawPath(outline, color = primary.copy(alpha = alpha), style = Stroke(width = 2.dp.toPx()))

    // Center brand title "LESONOS-MC"
    val textPaint = android.graphics.Paint().apply {
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = 20.dp.toPx()
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        color = Color(0xFFF8FAFC).copy(alpha = alpha).toArgb()
        letterSpacing = 0.12f
        setShadowLayer(16f, 0f, 0f, primary.copy(alpha = alpha).toArgb())
    }
    drawContext.canvas.nativeCanvas.drawText(
        "LESONOS-MC",
        cx,
        cubeY + s + 28.dp.toPx(),
        textPaint
    )
}
