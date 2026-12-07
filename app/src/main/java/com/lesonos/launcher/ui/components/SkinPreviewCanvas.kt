package com.lesonos.launcher.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class SkinPreviewMode { MODEL_3D, FLAT_2D_FRONT, FLAT_2D_BACK }

/**
 * Interactive 2D/3D Minecraft skin viewer directly rendering standard 64x64 / 64x32 skin textures
 * fetched from https://leson-os.online/skin_api.php?mode=proxy&username=...
 */
@Composable
fun SkinPreviewCard(
    skinBitmap: Bitmap?,
    username: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalLesonPalette.current
    var mode by remember { mutableStateOf(SkinPreviewMode.MODEL_3D) }
    var yawDeg by remember { mutableFloatStateOf(24f) }
    val imageBitmap = remember(skinBitmap) { skinBitmap?.asImageBitmap() }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF10131E), Color(0xFF0A0A0F))
                )
            )
            .border(1.dp, palette.borderPrimary, RoundedCornerShape(18.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (mode == SkinPreviewMode.MODEL_3D) "3D СКИН (крути пальцем)" else "2D ПРЕВЬЮ СКИНА",
                color = palette.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip("3D", mode == SkinPreviewMode.MODEL_3D) { mode = SkinPreviewMode.MODEL_3D }
                ModeChip("2D Фронт", mode == SkinPreviewMode.FLAT_2D_FRONT) { mode = SkinPreviewMode.FLAT_2D_FRONT }
                ModeChip("2D Спина", mode == SkinPreviewMode.FLAT_2D_BACK) { mode = SkinPreviewMode.FLAT_2D_BACK }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.radialGradient(
                        listOf(palette.primary.copy(alpha = 0.14f), Color(0xFF07080D))
                    )
                )
                .pointerInput(mode) {
                    if (mode == SkinPreviewMode.MODEL_3D) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            yawDeg = (yawDeg + dragAmount * 0.7f) % 360f
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (imageBitmap != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    when (mode) {
                        SkinPreviewMode.FLAT_2D_FRONT -> drawFlatSkin(imageBitmap, front = true)
                        SkinPreviewMode.FLAT_2D_BACK -> drawFlatSkin(imageBitmap, front = false)
                        SkinPreviewMode.MODEL_3D -> drawPseudo3DSkin(imageBitmap, yawDeg)
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("👤", fontSize = 44.sp)
                    Text(
                        text = username,
                        color = palette.textDim,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) palette.primary.copy(alpha = 0.24f) else palette.glass)
            .border(1.dp, if (selected) palette.primary else palette.border, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .let { mod ->
                mod.pointerInput(label) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.any { it.pressed }) onClick()
                        }
                    }
                }
            }
    ) {
        Text(
            text = label,
            color = if (selected) palette.primary else palette.textDim,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun DrawScope.drawSkinPart(
    bmp: ImageBitmap,
    sx: Int, sy: Int, sw: Int, sh: Int,
    dx: Float, dy: Float, dw: Float, dh: Float,
    shadeAlpha: Float = 0f
) {
    if (dw <= 0.5f || dh <= 0.5f) return
    val scaleX = bmp.width / 64f
    val scaleY = if (bmp.height >= 64) bmp.height / 64f else bmp.height / 32f
    if ((sy + sh) * scaleY > bmp.height) return
    drawImage(
        image = bmp,
        srcOffset = IntOffset((sx * scaleX).toInt(), (sy * scaleY).toInt()),
        srcSize = IntSize((sw * scaleX).toInt().coerceAtLeast(1), (sh * scaleY).toInt().coerceAtLeast(1)),
        dstOffset = IntOffset(dx.toInt(), dy.toInt()),
        dstSize = IntSize(dw.toInt().coerceAtLeast(1), dh.toInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.None
    )
    if (shadeAlpha > 0f) {
        drawRect(
            color = Color.Black.copy(alpha = shadeAlpha),
            topLeft = Offset(dx, dy),
            size = Size(dw, dh)
        )
    }
}

private fun DrawScope.drawFlatSkin(bmp: ImageBitmap, front: Boolean) {
    val unit = (size.height * 0.84f) / 32f
    val cx = size.width / 2f
    val top = (size.height - unit * 32f) / 2f
    val modern = bmp.height >= 64

    // Head (8x8)
    val hx = cx - 4 * unit
    if (front) {
        drawSkinPart(bmp, 8, 8, 8, 8, hx, top, 8 * unit, 8 * unit)
        drawSkinPart(bmp, 40, 8, 8, 8, hx - 0.3f * unit, top - 0.3f * unit, 8.6f * unit, 8.6f * unit)
    } else {
        drawSkinPart(bmp, 24, 8, 8, 8, hx, top, 8 * unit, 8 * unit)
        drawSkinPart(bmp, 56, 8, 8, 8, hx - 0.3f * unit, top - 0.3f * unit, 8.6f * unit, 8.6f * unit)
    }

    // Body (8x12)
    val bodyY = top + 8 * unit
    if (front) {
        drawSkinPart(bmp, 20, 20, 8, 12, cx - 4 * unit, bodyY, 8 * unit, 12 * unit)
        if (modern) drawSkinPart(bmp, 20, 36, 8, 12, cx - 4 * unit, bodyY, 8 * unit, 12 * unit)
    } else {
        drawSkinPart(bmp, 32, 20, 8, 12, cx - 4 * unit, bodyY, 8 * unit, 12 * unit)
        if (modern) drawSkinPart(bmp, 32, 36, 8, 12, cx - 4 * unit, bodyY, 8 * unit, 12 * unit)
    }

    // Arms (4x12)
    if (front) {
        drawSkinPart(bmp, 44, 20, 4, 12, cx - 8 * unit, bodyY, 4 * unit, 12 * unit)
        if (modern) {
            drawSkinPart(bmp, 36, 52, 4, 12, cx + 4 * unit, bodyY, 4 * unit, 12 * unit)
        } else {
            drawSkinPart(bmp, 44, 20, 4, 12, cx + 4 * unit, bodyY, 4 * unit, 12 * unit)
        }
    } else {
        drawSkinPart(bmp, 52, 20, 4, 12, cx + 4 * unit, bodyY, 4 * unit, 12 * unit)
        if (modern) {
            drawSkinPart(bmp, 44, 52, 4, 12, cx - 8 * unit, bodyY, 4 * unit, 12 * unit)
        } else {
            drawSkinPart(bmp, 52, 20, 4, 12, cx - 8 * unit, bodyY, 4 * unit, 12 * unit)
        }
    }

    // Legs (4x12)
    val legsY = bodyY + 12 * unit
    if (front) {
        drawSkinPart(bmp, 4, 20, 4, 12, cx - 4 * unit, legsY, 4 * unit, 12 * unit)
        if (modern) {
            drawSkinPart(bmp, 20, 52, 4, 12, cx, legsY, 4 * unit, 12 * unit)
        } else {
            drawSkinPart(bmp, 4, 20, 4, 12, cx, legsY, 4 * unit, 12 * unit)
        }
    } else {
        drawSkinPart(bmp, 12, 20, 4, 12, cx, legsY, 4 * unit, 12 * unit)
        if (modern) {
            drawSkinPart(bmp, 28, 52, 4, 12, cx - 4 * unit, legsY, 4 * unit, 12 * unit)
        } else {
            drawSkinPart(bmp, 12, 20, 4, 12, cx - 4 * unit, legsY, 4 * unit, 12 * unit)
        }
    }
}

private fun DrawScope.drawPseudo3DSkin(bmp: ImageBitmap, yawDeg: Float) {
    val norm = ((yawDeg % 360f) + 360f) % 360f
    val rad = Math.toRadians(norm.toDouble())
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    val showFront = cosA >= 0f
    val showRightSide = sinA >= 0f
    val frontWScale = abs(cosA)
    val sideWScale = abs(sinA)

    val unit = (size.height * 0.80f) / 32f
    val cx = size.width / 2f
    val top = (size.height - unit * 32f) / 2f

    // Ground shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.45f),
        topLeft = Offset(cx - 8f * unit, top + 31.2f * unit),
        size = Size(16f * unit, 2.4f * unit)
    )

    fun drawBox3D(
        centerOffsetUnitsX: Float,
        topUnitsY: Float,
        wUnits: Float,
        hUnits: Float,
        dUnits: Float,
        frontUV: IntArray,
        backUV: IntArray,
        rightUV: IntArray,
        leftUV: IntArray,
        hatFrontUV: IntArray? = null,
        hatBackUV: IntArray? = null
    ) {
        val xCenter = cx + centerOffsetUnitsX * unit * cosA
        val y = top + topUnitsY * unit
        val mainW = wUnits * unit * frontWScale
        val sideW = dUnits * unit * sideWScale
        val totalW = mainW + sideW
        val startX = xCenter - totalW / 2f
        val h = hUnits * unit

        val mainUv = if (showFront) frontUV else backUV
        val sideUv = if (showRightSide) rightUV else leftUV

        if (showRightSide) {
            drawSkinPart(bmp, sideUv[0], sideUv[1], sideUv[2], sideUv[3], startX, y, sideW, h, shadeAlpha = 0.24f)
            drawSkinPart(bmp, mainUv[0], mainUv[1], mainUv[2], mainUv[3], startX + sideW, y, mainW, h, shadeAlpha = 0.04f)
            val hatUv = if (showFront) hatFrontUV else hatBackUV
            if (hatUv != null) {
                drawSkinPart(bmp, hatUv[0], hatUv[1], hatUv[2], hatUv[3], startX + sideW - 1f, y - 1f, mainW + 2f, h + 2f)
            }
        } else {
            drawSkinPart(bmp, mainUv[0], mainUv[1], mainUv[2], mainUv[3], startX, y, mainW, h, shadeAlpha = 0.04f)
            val hatUv = if (showFront) hatFrontUV else hatBackUV
            if (hatUv != null) {
                drawSkinPart(bmp, hatUv[0], hatUv[1], hatUv[2], hatUv[3], startX - 1f, y - 1f, mainW + 2f, h + 2f)
            }
            drawSkinPart(bmp, sideUv[0], sideUv[1], sideUv[2], sideUv[3], startX + mainW, y, sideW, h, shadeAlpha = 0.24f)
        }
    }

    val modern = bmp.height >= 64
    // Legs
    drawBox3D(
        centerOffsetUnitsX = -2f, topUnitsY = 20f, wUnits = 4f, hUnits = 12f, dUnits = 4f,
        frontUV = intArrayOf(4, 20, 4, 12), backUV = intArrayOf(12, 20, 4, 12),
        rightUV = intArrayOf(0, 20, 4, 12), leftUV = intArrayOf(8, 20, 4, 12)
    )
    drawBox3D(
        centerOffsetUnitsX = 2f, topUnitsY = 20f, wUnits = 4f, hUnits = 12f, dUnits = 4f,
        frontUV = if (modern) intArrayOf(20, 52, 4, 12) else intArrayOf(4, 20, 4, 12),
        backUV = if (modern) intArrayOf(28, 52, 4, 12) else intArrayOf(12, 20, 4, 12),
        rightUV = if (modern) intArrayOf(16, 52, 4, 12) else intArrayOf(0, 20, 4, 12),
        leftUV = if (modern) intArrayOf(24, 52, 4, 12) else intArrayOf(8, 20, 4, 12)
    )

    // Back arm first depending on rotation
    val drawLeftArm = {
        drawBox3D(
            centerOffsetUnitsX = 6f, topUnitsY = 8f, wUnits = 4f, hUnits = 12f, dUnits = 4f,
            frontUV = if (modern) intArrayOf(36, 52, 4, 12) else intArrayOf(44, 20, 4, 12),
            backUV = if (modern) intArrayOf(44, 52, 4, 12) else intArrayOf(52, 20, 4, 12),
            rightUV = if (modern) intArrayOf(32, 52, 4, 12) else intArrayOf(40, 20, 4, 12),
            leftUV = if (modern) intArrayOf(40, 52, 4, 12) else intArrayOf(48, 20, 4, 12)
        )
    }
    val drawRightArm = {
        drawBox3D(
            centerOffsetUnitsX = -6f, topUnitsY = 8f, wUnits = 4f, hUnits = 12f, dUnits = 4f,
            frontUV = intArrayOf(44, 20, 4, 12), backUV = intArrayOf(52, 20, 4, 12),
            rightUV = intArrayOf(40, 20, 4, 12), leftUV = intArrayOf(48, 20, 4, 12)
        )
    }

    if (showRightSide) drawLeftArm() else drawRightArm()

    // Torso
    drawBox3D(
        centerOffsetUnitsX = 0f, topUnitsY = 8f, wUnits = 8f, hUnits = 12f, dUnits = 4f,
        frontUV = intArrayOf(20, 20, 8, 12), backUV = intArrayOf(32, 20, 8, 12),
        rightUV = intArrayOf(16, 20, 4, 12), leftUV = intArrayOf(28, 20, 4, 12)
    )

    if (showRightSide) drawRightArm() else drawLeftArm()

    // Head + Hat layer
    drawBox3D(
        centerOffsetUnitsX = 0f, topUnitsY = 0f, wUnits = 8f, hUnits = 8f, dUnits = 8f,
        frontUV = intArrayOf(8, 8, 8, 8), backUV = intArrayOf(24, 8, 8, 8),
        rightUV = intArrayOf(0, 8, 8, 8), leftUV = intArrayOf(16, 8, 8, 8),
        hatFrontUV = intArrayOf(40, 8, 8, 8), hatBackUV = intArrayOf(56, 8, 8, 8)
    )
}
