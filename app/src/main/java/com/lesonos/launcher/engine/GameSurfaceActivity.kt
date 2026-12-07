package com.lesonos.launcher.engine

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lesonos.launcher.data.model.TouchLayoutPreset
import com.lesonos.launcher.data.store.LauncherLogger
import com.lesonos.launcher.ui.theme.LesonSeasonalTheme
import java.io.File
import kotlin.math.roundToInt

/**
 * Fullscreen landscape game container with mobile Touch Control HUD (virtual joystick / D-Pad,
 * hotbar 1-9, action buttons, live console drawer) and JRE 25 / Pojav-Zalith runtime status.
 */
class GameSurfaceActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SERVER_ID = "server_id"
        const val EXTRA_SERVER_NAME = "server_name"
        const val EXTRA_SERVER_ADDR = "server_addr"
        const val EXTRA_MC_VERSION = "mc_version"
        const val EXTRA_USERNAME = "username"
        const val EXTRA_UUID = "uuid"
        const val EXTRA_INSTANCE_DIR = "instance_dir"
        const val EXTRA_RENDERER = "renderer"
        const val EXTRA_RAM_MB = "ram_mb"
        const val EXTRA_TOUCH_LAYOUT = "touch_layout"
        const val EXTRA_TOUCH_OPACITY = "touch_opacity"
        const val EXTRA_TOUCH_SCALE = "touch_scale"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val serverName = intent.getStringExtra(EXTRA_SERVER_NAME) ?: "LesonOS-MC"
        val serverAddr = intent.getStringExtra(EXTRA_SERVER_ADDR) ?: "leson-os.online"
        val mcVersion = intent.getStringExtra(EXTRA_MC_VERSION) ?: "26.3"
        val username = intent.getStringExtra(EXTRA_USERNAME) ?: "Player"
        val instanceDir = intent.getStringExtra(EXTRA_INSTANCE_DIR).orEmpty()
        val renderer = intent.getStringExtra(EXTRA_RENDERER) ?: "MobileGlues"
        val ramMb = intent.getIntExtra(EXTRA_RAM_MB, 3072)
        val touchLayout = TouchLayoutPreset.fromId(intent.getStringExtra(EXTRA_TOUCH_LAYOUT).orEmpty())
        val touchOpacity = intent.getFloatExtra(EXTRA_TOUCH_OPACITY, 0.78f)
        val touchScale = intent.getFloatExtra(EXTRA_TOUCH_SCALE, 1.0f)

        val bridge = RuntimeCoreBridge(this)
        val jreReady = bridge.hasEmbeddedJre25()

        setContent {
            val palette = LesonSeasonalTheme.currentPalette()
            GameSurfaceScreen(
                serverName = serverName,
                serverAddr = serverAddr,
                mcVersion = mcVersion,
                username = username,
                instanceDir = instanceDir,
                renderer = renderer,
                ramMb = ramMb,
                touchLayout = touchLayout,
                touchOpacity = touchOpacity,
                touchScale = touchScale,
                jreReady = jreReady,
                abi = bridge.devicePrimaryAbi(),
                primaryColor = palette.primary,
                accentColor = palette.accent,
                onOpenUrl = { url ->
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                },
                onLaunchBedrock = { bridge.launchBedrockFallback() },
                onExit = { finish() }
            )
        }
    }
}

@Composable
private fun GameSurfaceScreen(
    serverName: String,
    serverAddr: String,
    mcVersion: String,
    username: String,
    instanceDir: String,
    renderer: String,
    ramMb: Int,
    touchLayout: TouchLayoutPreset,
    touchOpacity: Float,
    touchScale: Float,
    jreReady: Boolean,
    abi: String,
    primaryColor: Color,
    accentColor: Color,
    onOpenUrl: (String) -> Unit,
    onLaunchBedrock: () -> Unit,
    onExit: () -> Unit
) {
    val logs by LauncherLogger.logs.collectAsState()
    var showConsole by remember { mutableStateOf(false) }
    var selectedSlot by remember { mutableIntStateOf(0) }
    var lastAction by remember { mutableStateOf("Ожидание ввода") }
    var joyX by remember { mutableFloatStateOf(0f) }
    var joyY by remember { mutableFloatStateOf(0f) }
    var lookYaw by remember { mutableFloatStateOf(0f) }
    var lookPitch by remember { mutableFloatStateOf(0f) }

    val modsCount = remember(instanceDir) {
        runCatching { File(instanceDir, "mods").listFiles()?.count { it.name.endsWith(".jar") } ?: 0 }
            .getOrDefault(0)
    }

    LaunchedEffect(Unit) {
        LauncherLogger.info("GameHUD", "Сессия: $username @ $serverAddr | MC $mcVersion Fabric | Модов: $modsCount | ABI: $abi")
        if (!jreReady) {
            LauncherLogger.warn(
                "Runtime",
                "Встроенный Android JRE 25 (bionic) не установлен. Установите ZalithLauncher 2 / MojoLauncher Core или используйте Bedrock fallback."
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF10131C), Color(0xFF050507))
                )
            )
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount ->
                    lookYaw = (lookYaw + dragAmount.x * 0.15f) % 360f
                    lookPitch = (lookPitch + dragAmount.y * 0.15f).coerceIn(-90f, 90f)
                }
            }
    ) {
        // Center runtime viewport / status card
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.56f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xCC12131A))
                .border(1.dp, primaryColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "LESONOS ENGINE • MC $mcVersion FABRIC",
                    color = primaryColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "$serverName ($serverAddr)",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Игрок: $username  •  Модов: $modsCount  •  RAM: $ramMb МБ  •  $renderer",
                    color = Color(0xFFA1A1AA),
                    fontSize = 12.sp
                )
                Text(
                    text = if (jreReady) {
                        "Android OpenJDK 25 готов. Камера: Yaw ${lookYaw.roundToInt()}° / Pitch ${lookPitch.roundToInt()}° • Действие: $lastAction"
                    } else {
                        "Профиль MC $mcVersion Fabric + Fabulously Optimized + VoiceChat + servers.dat (acceptTextures=1) полностью синхронизирован!\n" +
                            "Для запуска JVM на Android ($abi) подключите ядро ZalithLauncher 2 или MojoLauncher (или войдите через Bedrock :19132)."
                    },
                    color = Color(0xFFE4E4E7),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Button(
                        onClick = { onOpenUrl(RuntimeCoreBridge.URL_ZALITH_RELEASES) },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor, contentColor = Color.Black),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Zalith 2 Core", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { onOpenUrl(RuntimeCoreBridge.URL_MOJO_RELEASES) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Mojo Core", color = accentColor, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onLaunchBedrock,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Bedrock :19132", color = Color(0xFF00E676), fontSize = 12.sp)
                    }
                }
            }
        }

        // Top HUD bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudPill("● $serverAddr", Color(0xFF00E676))
                HudPill("HUD: ${touchLayout.id.uppercase()}", accentColor)
                HudPill(lastAction, primaryColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionChip("Консоль", accentColor) { showConsole = !showConsole }
                HudActionChip("Выход", Color(0xFFFF5252), onExit)
            }
        }

        // Left Touch Controls (Thumbstick or D-Pad)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 24.dp)
                .alpha(touchOpacity)
        ) {
            if (touchLayout == TouchLayoutPreset.DPAD) {
                val btnSz = (48 * touchScale).dp
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TouchButton("▲", btnSz, primaryColor) { lastAction = "Вперёд (W)" }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TouchButton("◀", btnSz, primaryColor) { lastAction = "Влево (A)" }
                        TouchButton("●", btnSz, accentColor) { lastAction = "Присесть (Shift)" }
                        TouchButton("▶", btnSz, primaryColor) { lastAction = "Вправо (D)" }
                    }
                    TouchButton("▼", btnSz, primaryColor) { lastAction = "Назад (S)" }
                }
            } else {
                val baseSize = (132 * touchScale).dp
                val knobSize = (52 * touchScale).dp
                Box(
                    modifier = Modifier
                        .size(baseSize)
                        .clip(CircleShape)
                        .background(Color(0x66141418))
                        .border(2.dp, primaryColor.copy(alpha = 0.55f), CircleShape)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = { joyX = 0f; joyY = 0f; lastAction = "Стоп" },
                                onDragCancel = { joyX = 0f; joyY = 0f },
                                onDrag = { _, drag ->
                                    joyX = (joyX + drag.x).coerceIn(-42f, 42f)
                                    joyY = (joyY + drag.y).coerceIn(-42f, 42f)
                                    lastAction = "Джойстик (${joyX.roundToInt()}, ${joyY.roundToInt()})"
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(joyX.roundToInt(), joyY.roundToInt()) }
                            .size(knobSize)
                            .clip(CircleShape)
                            .background(primaryColor.copy(alpha = 0.85f))
                    )
                }
            }
        }

        // Right Touch Action Cluster (Jump / Attack / Use / VoiceChat PTT / Chat / Inv)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 24.dp)
                .alpha(touchOpacity),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            val sz = (52 * touchScale).dp
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TouchButton("MIC", sz, Color(0xFFB388FF)) { lastAction = "VoiceChat PTT (V)" }
                TouchButton("CHAT", sz, accentColor) { lastAction = "Чат (T)" }
                TouchButton("INV", sz, accentColor) { lastAction = "Инвентарь (E)" }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TouchButton("ATK", sz, Color(0xFFFF5252)) { lastAction = "Атака (LMB)" }
                TouchButton("USE", sz, primaryColor) { lastAction = "Использовать (RMB)" }
                TouchButton("JMP", (60 * touchScale).dp, Color(0xFF00E676)) { lastAction = "Прыжок (Space)" }
            }
        }

        // Bottom Center Hotbar 1-9
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
                .alpha(touchOpacity)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x99121216))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            for (slot in 0..8) {
                val active = slot == selectedSlot
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) primaryColor.copy(alpha = 0.35f) else Color.Transparent)
                        .border(
                            1.dp,
                            if (active) primaryColor else Color.White.copy(alpha = 0.12f),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            selectedSlot = slot
                            lastAction = "Слот ${slot + 1}"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${slot + 1}",
                        color = if (active) Color.White else Color(0xFFA1A1AA),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Collapsible Console Overlay
        if (showConsole) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 52.dp, end = 14.dp)
                    .width(360.dp)
                    .height(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE08080C))
                    .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items(logs.takeLast(40)) { entry ->
                        Text(
                            text = "[${entry.timestamp}] [${entry.tag}] ${entry.message}",
                            color = Color(0xFFD4D4D8),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HudPill(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xAA141418))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HudActionChip(text: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.22f))
            .border(1.dp, color.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text = text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TouchButton(
    label: String,
    size: androidx.compose.ui.unit.Dp,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x88141418))
            .border(1.5.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
    }
}
