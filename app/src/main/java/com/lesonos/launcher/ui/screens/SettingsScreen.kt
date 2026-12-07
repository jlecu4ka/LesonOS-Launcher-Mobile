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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    onSelectBedrockVersion: (String) -> Unit,
    onDownloadSelectedBedrock: () -> Unit,
    onDownloadFromGooglePlay: () -> Unit,
    onOpenGooglePlayAuth: () -> Unit,
    onLogoutGooglePlay: () -> Unit,
    onRequestIgnoreBattery: () -> Unit,
    onImportLocalApk: () -> Unit,
    onInstallCachedApk: (File) -> Unit,
    onClearBedrockCache: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUnlockDevKey: (String) -> Boolean,
    onLockDevMode: () -> Unit,
    // Hidden Developer-only Java callbacks
    onLaunchDevJava: () -> Unit,
    onImportShaderPack: () -> Unit,
    onDeleteShaderPack: (File) -> Unit,
    onClearJavaCache: () -> Unit,
    onTestTouchHud: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    val s = state.settings
    var devKeyInput by remember { mutableStateOf("") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.primary,
        unfocusedBorderColor = palette.border,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = palette.primary,
        unfocusedLabelColor = palette.textDim,
        cursorColor = palette.primary
    )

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
                        text = "v${BuildConfig.VERSION_NAME} • ${state.deviceAbi} • Bedrock / GeyserMC",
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

        // 0. Google Play Direct Installer Card (LeviLauncher v1.7.0+ style)
        item {
            GlassCard(highlighted = state.googlePlayAccount != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Установщик Google Play (Лицензия)",
                        color = palette.text,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    BadgePill(
                        text = if (state.googlePlayAccount != null) "ПОДКЛЮЧЁН" else "НЕ ВОШЁЛ",
                        color = if (state.googlePlayAccount != null) palette.success else palette.accent
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (state.googlePlayAccount != null) {
                        "Аккаунт: ${state.googlePlayAccount.email}" +
                            if (state.playStoreLatestVersion.isNotBlank()) " • В Google Play: ${state.playStoreLatestVersion}" else ""
                    } else {
                        "Войдите в Google-аккаунт с купленным Minecraft Bedrock, чтобы напрямую скачивать и устанавливать официальные Split-APK."
                    },
                    color = palette.textDim,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.googlePlayAccount != null) {
                        NeonPrimaryButton(
                            text = "⬇ СКАЧАТЬ ИЗ GOOGLE PLAY",
                            onClick = onDownloadFromGooglePlay,
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "Выйти",
                            onClick = onLogoutGooglePlay
                        )
                    } else {
                        NeonPrimaryButton(
                            text = "▶ ВОЙТИ В GOOGLE PLAY",
                            onClick = onOpenGooglePlayAuth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 1. Bedrock Version & APK Installer Management
        item {
            GlassCard {
                Text(
                    text = "Minecraft Bedrock Edition (ARM / Планшет)",
                    color = palette.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(4.dp))
                val instLabel = if (state.installedBedrock.installed) {
                    "Установлено: ${state.installedBedrock.versionName.ifBlank { "Да" }}"
                } else "Не установлен на устройстве"
                Text(
                    text = "$instLabel • Geyser: ${state.geyserStatus.version} (${state.geyserStatus.transport})",
                    color = palette.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.bedrockVersions.forEach { ver ->
                        val selected = state.selectedBedrockEntry?.version == ver.version
                        SelectableOptionRow(
                            title = ver.label,
                            subtitle = ver.notes,
                            selected = selected,
                            onClick = { onSelectBedrockVersion(ver.version) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = s.customBedrockApkUrl,
                    onValueChange = { url -> onUpdateSettings { it.copy(customBedrockApkUrl = url) } },
                    label = { Text("Прямая ссылка на APK Bedrock (опционально)") },
                    placeholder = { Text("https://.../Minecraft-Bedrock-arm64.apk", color = palette.textMute, fontSize = 11.sp) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeonPrimaryButton(
                        text = "⬇ СКАЧАТЬ APK",
                        onClick = onDownloadSelectedBedrock,
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = "📦 .APK / .APKS",
                        onClick = onImportLocalApk,
                        accentBorder = true
                    )
                }

                if (state.cachedBedrockApks.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Скачанные APK / APKS установщики:",
                        color = palette.textMute,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.cachedBedrockApks.forEach { apk ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.glass)
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(apk.name, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${apk.length() / (1024 * 1024)} МБ", color = palette.textMute, fontSize = 10.sp)
                                }
                                Text(
                                    text = "Установить",
                                    color = palette.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onInstallCachedApk(apk) }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeonSecondaryButton(
                        text = "Разрешение установки APK",
                        onClick = onOpenInstallPermission,
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = "🗑 Очистить APK",
                        onClick = onClearBedrockCache
                    )
                }
            }
        }

        // 2. Stability, Anti-Disconnect & Interface
        item {
            GlassCard {
                Text("Стабильность соединения и запуск", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                SettingToggleRow(
                    title = "Foreground Service (удерживать сессию при сворачивании, защита от вылетов)",
                    checked = s.keepAliveForegroundService,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(keepAliveForegroundService = c) } }
                )
                SettingToggleRow(
                    title = "Автоподключение к серверу при запуске Bedrock",
                    checked = s.autoConnectOnLaunch,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(autoConnectOnLaunch = c) } }
                )
                SettingToggleRow(
                    title = "Битмап Voxel-переходы при навигации (как на сайте)",
                    checked = s.voxelTransitionsEnabled,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(voxelTransitionsEnabled = c) } }
                )
                Spacer(Modifier.height(8.dp))
                NeonSecondaryButton(
                    text = if (state.batteryOptimizationIgnored)
                        "✓ Оптимизация батареи отключена (Doze не рвёт сеть)"
                    else
                        "⚡ Отключить оптимизацию батареи (фикс вылетов в фоне)",
                    onClick = onRequestIgnoreBattery,
                    accentBorder = !state.batteryOptimizationIgnored,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                NeonSecondaryButton(
                    text = "GitHub Releases ↗",
                    onClick = { onOpenUrl("https://github.com/${BuildConfig.GITHUB_REPO}/releases") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3. Discreet Developer Access Gate (keeps Java experiments completely hidden by default)
        item {
            GlassCard(highlighted = s.devJavaUnlocked) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (s.devJavaUnlocked) "Режим разработчика (активен)" else "Доступ разработчика",
                        color = if (s.devJavaUnlocked) palette.primary else palette.textDim,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    if (s.devJavaUnlocked) {
                        BadgePill("DEV KEY OK", palette.success)
                    }
                }
                Spacer(Modifier.height(6.dp))

                if (!s.devJavaUnlocked) {
                    Text(
                        text = "Скрытые экспериментальные функции доступны только по ключу разработчика.",
                        color = palette.textMute,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = devKeyInput,
                            onValueChange = { devKeyInput = it },
                            label = { Text("Ключ разработчика") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            colors = fieldColors,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "Открыть",
                            accentBorder = true,
                            onClick = {
                                if (onUnlockDevKey(devKeyInput)) {
                                    devKeyInput = ""
                                }
                            }
                        )
                    }
                } else {
                    Text(
                        text = "Экспериментальный модуль Java Edition (MC 26.3 Fabric) разблокирован для тестирования.",
                        color = palette.textDim,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))

                    val maxRamSlider = ((state.totalDeviceRamMb * 0.72f).roundToInt() / 256 * 256).coerceIn(2048, 8192)
                    Text("JVM RAM: ${s.ramMaxMb} МБ", color = palette.textDim, fontSize = 12.sp)
                    Slider(
                        value = s.ramMaxMb.coerceIn(1024, maxRamSlider).toFloat(),
                        onValueChange = { v ->
                            val stepped = (v.roundToInt() / 256) * 256
                            onUpdateSettings { it.copy(ramMaxMb = stepped.coerceAtLeast(1024)) }
                        },
                        valueRange = 1024f..maxRamSlider.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                    )

                    Text("Рендер Java:", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RendererBackend.entries.forEach { backend ->
                            SelectableOptionRow(
                                title = backend.title,
                                subtitle = backend.subtitle,
                                selected = s.rendererId == backend.id,
                                onClick = { onUpdateSettings { it.copy(rendererId = backend.id) } }
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("Сенсорный HUD (Java):", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TouchLayoutPreset.entries.forEach { preset ->
                            SelectableOptionRow(
                                title = preset.title,
                                subtitle = "HUD: ${preset.id}",
                                selected = s.touchLayoutId == preset.id,
                                onClick = { onUpdateSettings { it.copy(touchLayoutId = preset.id) } }
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("Движок запуска (Java):", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonPrimaryButton(
                            text = "▶ ТЕСТ JAVA 26.3",
                            onClick = onLaunchDevJava,
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "HUD",
                            onClick = onTestTouchHud
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonSecondaryButton(
                            text = "✨ Шейдер Iris",
                            onClick = onImportShaderPack,
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "🗑 Кэш Java",
                            onClick = onClearJavaCache
                        )
                    }

                    if (state.shaderPacks.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        state.shaderPacks.forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(file.name, color = palette.textDim, fontSize = 11.sp)
                                Text(
                                    "✕",
                                    color = palette.danger,
                                    modifier = Modifier.clickable { onDeleteShaderPack(file) }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    NeonSecondaryButton(
                        text = "🔒 Скрыть режим разработчика",
                        onClick = onLockDevMode,
                        modifier = Modifier.fillMaxWidth()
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
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = palette.textDim, fontSize = 11.sp, lineHeight = 14.sp)
            }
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
