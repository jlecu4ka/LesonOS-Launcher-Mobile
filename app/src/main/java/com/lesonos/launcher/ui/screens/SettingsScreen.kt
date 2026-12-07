package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.BuildConfig
import com.lesonos.launcher.data.model.LaunchEngineMode
import com.lesonos.launcher.data.model.LauncherSettings
import com.lesonos.launcher.data.model.RendererBackend
import com.lesonos.launcher.data.model.TouchLayoutPreset
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import java.io.File
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: LauncherUiState,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onImportShaderPack: () -> Unit,
    onDeleteShaderPack: (File) -> Unit,
    onClearCache: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onTestTouchHud: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val s = state.settings
    val maxRamSlider = ((state.totalDeviceRamMb * 0.72f).roundToInt() / 256 * 256).coerceIn(2048, 8192)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Настройки лаунчера",
                        color = palette.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} • ABI: ${state.deviceAbi} • ОЗУ: ${(state.totalDeviceRamMb / 1024f).let { String.format("%.1f", it) }} ГБ",
                        color = palette.textDim,
                        fontSize = 11.sp
                    )
                }
                NeonSecondaryButton(text = "↻ Обновления", onClick = onCheckUpdates)
            }
        }

        // Update available banner
        state.updateInfo?.takeIf { it.hasUpdate }?.let { upd ->
            item {
                GlassCard(highlighted = true) {
                    Text(
                        text = "Доступна новая версия ${upd.latestTag}!",
                        color = palette.primary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    NeonPrimaryButton(
                        text = "СКАЧАТЬ ОБНОВЛЕНИЕ APK",
                        onClick = { onOpenUrl(upd.downloadUrl) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 1. RAM Allocation
        item {
            GlassCard {
                Text("Оперативная память (RAM / JVM)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Выделено максимум: ${s.ramMaxMb} МБ (рекомендуется 2048–4096 МБ для MC 26.3 Fabric)",
                    color = palette.textDim,
                    fontSize = 12.sp
                )
                Slider(
                    value = s.ramMaxMb.coerceIn(1024, maxRamSlider).toFloat(),
                    onValueChange = { v ->
                        val stepped = (v.roundToInt() / 256) * 256
                        onUpdateSettings { cur ->
                            cur.copy(
                                ramMaxMb = stepped.coerceAtLeast(1024),
                                ramMinMb = cur.ramMinMb.coerceAtMost(stepped.coerceAtLeast(1024))
                            )
                        }
                    },
                    valueRange = 1024f..maxRamSlider.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = palette.primary,
                        activeTrackColor = palette.primary,
                        inactiveTrackColor = Color(0x22FFFFFF)
                    )
                )
                Text("Минимум (-Xms): ${s.ramMinMb} МБ", color = palette.textDim, fontSize = 12.sp)
                Slider(
                    value = s.ramMinMb.coerceIn(512, s.ramMaxMb).toFloat(),
                    onValueChange = { v ->
                        val stepped = (v.roundToInt() / 256) * 256
                        onUpdateSettings { it.copy(ramMinMb = stepped.coerceIn(512, it.ramMaxMb)) }
                    },
                    valueRange = 512f..s.ramMaxMb.coerceAtLeast(1024).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = Color(0x22FFFFFF)
                    )
                )
                Text("Масштаб рендера: ${s.renderScalePercent}%", color = palette.textDim, fontSize = 12.sp)
                Slider(
                    value = s.renderScalePercent.toFloat(),
                    onValueChange = { v ->
                        onUpdateSettings { it.copy(renderScalePercent = (v.roundToInt() / 5) * 5) }
                    },
                    valueRange = 50f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent2,
                        activeTrackColor = palette.accent2,
                        inactiveTrackColor = Color(0x22FFFFFF)
                    )
                )
            }
        }

        // 2. Graphics Renderer (OpenGL / Vulkan / Zink / GL4ES)
        item {
            GlassCard {
                Text("Графический рендер (OpenGL / Vulkan / Zink)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RendererBackend.entries.forEach { backend ->
                        val selected = s.rendererId == backend.id
                        SelectableOptionRow(
                            title = backend.title,
                            subtitle = backend.subtitle,
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(rendererId = backend.id) } }
                        )
                    }
                }
            }
        }

        // 3. Touch Controls
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Сенсорное управление", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Switch(
                        checked = s.touchControlsEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(touchControlsEnabled = checked) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = palette.primary)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TouchLayoutPreset.entries.forEach { preset ->
                        SelectableOptionRow(
                            title = preset.title,
                            subtitle = "Раскладка HUD: ${preset.id}",
                            selected = s.touchLayoutId == preset.id,
                            onClick = { onUpdateSettings { it.copy(touchLayoutId = preset.id) } }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Прозрачность кнопок: ${(s.touchOpacity * 100).roundToInt()}%", color = palette.textDim, fontSize = 12.sp)
                Slider(
                    value = s.touchOpacity,
                    onValueChange = { v -> onUpdateSettings { it.copy(touchOpacity = v) } },
                    valueRange = 0.25f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                )
                Text("Размер кнопок: ${(s.touchScale * 100).roundToInt()}%", color = palette.textDim, fontSize = 12.sp)
                Slider(
                    value = s.touchScale,
                    onValueChange = { v -> onUpdateSettings { it.copy(touchScale = v) } },
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                )
                NeonSecondaryButton(
                    text = "🎮 Проверить сенсорный HUD",
                    onClick = onTestTouchHud,
                    accentBorder = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 4. Iris Shaders & Profile Options
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Шейдеры Iris (MC 26.3)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Включён мод Iris 1.12.3 + Sodium 0.9.4", color = palette.textDim, fontSize = 11.sp)
                    }
                    Switch(
                        checked = s.irisShadersEnabled,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(irisShadersEnabled = c) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = palette.primary)
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (state.shaderPacks.isEmpty()) {
                    Text(
                        text = "Папка shaderpacks пуста. Импортируйте .zip шейдер (например Complementary / BSL / MakeUp).",
                        color = palette.textMute,
                        fontSize = 12.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.shaderPacks.forEach { file ->
                            val active = s.selectedShaderPack == file.name
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) palette.primary.copy(alpha = 0.16f) else palette.glass)
                                    .border(1.dp, if (active) palette.primary else palette.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(selectedShaderPack = file.name, irisShadersEnabled = true) } }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(file.name, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(
                                    "✕",
                                    color = palette.danger,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onDeleteShaderPack(file) }.padding(start = 10.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                NeonSecondaryButton(
                    text = "✨ Импортировать шейдерпак (.zip)",
                    onClick = onImportShaderPack,
                    accentBorder = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Автоподключение к серверу при запуске",
                    checked = s.autoConnect,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(autoConnect = c) } }
                )
                SettingToggleRow(
                    title = "Автопринятие ресурспаков (servers.dat acceptTextures=1)",
                    checked = s.autoAcceptResourcePack,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(autoAcceptResourcePack = c) } }
                )
            }
        }

        // 5. Java Launch Core Integration (Zalith / Mojo / Pojav / Embedded)
        item {
            GlassCard {
                Text("Движок запуска MC Java (Core)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Интеграция с открытыми ядрами Android MC Java (ZalithLauncher 2 / MojoLauncher / PojavLauncher) + встроенный HUD.",
                    color = palette.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LaunchEngineMode.entries.forEach { mode ->
                        SelectableOptionRow(
                            title = mode.title,
                            subtitle = mode.subtitle,
                            selected = s.launchEngineId == mode.id,
                            onClick = { onUpdateSettings { it.copy(launchEngineId = mode.id) } }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Обнаруженные ядра на устройстве:", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.detectedCores.forEach { core ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.glass)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(core.label, color = palette.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            if (core.installed) {
                                BadgePill("УСТАНОВЛЕНО", palette.success)
                            } else {
                                Text(
                                    text = "Скачать ↗",
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onOpenUrl(core.downloadUrl) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. JVM Args & Maintenance
        item {
            GlassCard {
                Text("Флаги JVM и обслуживание", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = s.jvmExtraArgs,
                    onValueChange = { v -> onUpdateSettings { it.copy(jvmExtraArgs = v) } },
                    label = { Text("Дополнительные JVM-флаги") },
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = palette.border,
                        focusedLabelColor = palette.primary,
                        unfocusedLabelColor = palette.textDim
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonSecondaryButton(
                        text = "🗑 Очистить кэш",
                        onClick = onClearCache,
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = "GitHub Releases ↗",
                        onClick = { onOpenUrl("https://github.com/${BuildConfig.GITHUB_REPO}/releases") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun SelectableOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) palette.primary.copy(alpha = 0.16f) else palette.glass)
            .border(1.dp, if (selected) palette.primary else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (selected) Color.White else palette.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = palette.textDim, fontSize = 11.sp, lineHeight = 14.sp)
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.primary)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("✓", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalLesonPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = palette.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = palette.primary)
        )
    }
}
