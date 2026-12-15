package com.lesonos.launcher.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.data.model.NewsItem
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.components.StatusDot
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayScreen(
    state: LauncherUiState,
    onPlayOrInstallBedrock: () -> Unit,
    onDownloadSelectedBedrock: () -> Unit,
    onDownloadFromGooglePlay: () -> Unit,
    onOpenGooglePlayAuth: () -> Unit,
    onImportLocalApk: () -> Unit,
    onAddServerToBedrock: () -> Unit,
    onSelectBedrockVersion: (String) -> Unit,
    onToggleAutoConnect: (Boolean) -> Unit,
    onRefreshBedrock: () -> Unit,
    onDownloadLesonPack: () -> Unit,
    onOpenPacksAndShaders: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenAllNews: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    val server = state.activeServer
    val installed = state.installedBedrock
    val geyser = state.geyserStatus
    val selectedVer = state.selectedBedrockEntry

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Card — 100% Mobile Minecraft Bedrock + GeyserMC
        item {
            GlassCard(
                highlighted = true,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.glass)
                            .border(1.dp, palette.borderPrimary, RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        StatusDot(online = geyser.online || state.serverStatus.online)
                        Text(
                            text = "BEDROCK • ${geyser.transport.uppercase()}",
                            color = palette.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                    BadgePill(text = palette.season.label, color = palette.accent)
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = server.name,
                    style = TextStyle(
                        brush = Brush.linearGradient(listOf(Color.White, palette.primary, palette.accent)),
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    )
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = "Мобильный вход на LesonOS-MC через GeyserMC (NetherNet / RakNet). Поддержка установки из Google Play и .apk/.apks.",
                    color = palette.textDim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                Spacer(Modifier.height(14.dp))

                // 4 Live Bedrock Status Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetaChip(
                        label = "АКТУАЛЬНАЯ GEYSER",
                        value = "Bedrock ${geyser.version}",
                        accentColor = palette.success,
                        modifier = Modifier.weight(1f)
                    )
                    MetaChip(
                        label = "УСТАНОВЛЕНО",
                        value = if (installed.installed) {
                            installed.versionName.ifBlank { "Установлен ✓" }
                        } else "Не установлен",
                        accentColor = if (installed.installed) palette.accent else palette.danger,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetaChip(
                        label = "СЕРВЕР (TCP+UDP)",
                        value = "${server.address}:${server.bedrockPort}",
                        modifier = Modifier.weight(1f)
                    )
                    MetaChip(
                        label = "ПИНГ / ОНЛАЙН",
                        value = buildString {
                            val on = if (geyser.online) geyser.playersOnline else state.serverStatus.players
                            val mx = if (geyser.online) geyser.playersMax else state.serverStatus.max
                            append("$on/$mx")
                            if (geyser.pingMs > 0) append(" • ${geyser.pingMs} ms")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Bedrock Version Selector
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ВЫБОР ВЕРСИИ BEDROCK (2026)",
                        color = palette.textMute,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "↻ Проверить",
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onRefreshBedrock)
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.bedrockVersions.forEach { entry ->
                        val isSel = selectedVer?.version == entry.version
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .clip(shape)
                                .background(if (isSel) palette.primary.copy(alpha = 0.22f) else palette.glass)
                                .border(1.dp, if (isSel) palette.primary else palette.border, shape)
                                .clickable { onSelectBedrockVersion(entry.version) }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = entry.version,
                                color = if (isSel) Color.White else palette.textDim,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (entry.recommended) {
                                Text(
                                    text = "★ GEYSER",
                                    color = palette.success,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else if (entry.channel == "beta") {
                                Text(
                                    text = "BETA",
                                    color = palette.accent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
                if (selectedVer != null && selectedVer.notes.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = selectedVer.notes,
                        color = palette.textDim,
                        fontSize = 11.sp
                    )
                }

                // Download Progress Bar
                AnimatedVisibility(visible = state.syncProgress.active) {
                    Column(modifier = Modifier.padding(top = 14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = state.syncProgress.message,
                                color = palette.textDim,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${state.syncProgress.percent}%",
                                color = palette.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x1AFFFFFF))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(
                                        (state.syncProgress.percent.coerceIn(0, 100) / 100f).coerceAtLeast(0.03f)
                                    )
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        Brush.horizontalGradient(listOf(palette.primary, palette.accent))
                                    )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Optional Auto-Connect Checkbox (OFF by default!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x0AFFFFFF))
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .clickable { onToggleAutoConnect(!state.settings.autoConnectOnLaunch) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = state.settings.autoConnectOnLaunch,
                        onCheckedChange = onToggleAutoConnect,
                        colors = CheckboxDefaults.colors(
                            checkedColor = palette.primary,
                            checkmarkColor = Color.Black,
                            uncheckedColor = palette.textDim
                        )
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Автоподключение к серверу при запуске",
                            color = palette.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (state.settings.autoConnectOnLaunch)
                                "Передаст ${server.address}:${server.bedrockPort} при старте игры"
                            else
                                "Выключено — откроет чистый Minecraft Bedrock без пересоздания сессии",
                            color = palette.textMute,
                            fontSize = 10.sp
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Primary Action Button: Launch if installed, otherwise Download & Install selected version
                val primaryLabel = when {
                    state.syncProgress.active -> "⏳ ЗАГРУЗКА BEDROCK ${selectedVer?.version.orEmpty()}..."
                    installed.installed -> "▶ ИГРАТЬ В MINECRAFT BEDROCK"
                    state.googlePlayAccount != null -> "⬇ УСТАНОВИТЬ ИЗ GOOGLE PLAY"
                    else -> "⬇ СКАЧАТЬ И УСТАНОВИТЬ BEDROCK ${selectedVer?.version ?: geyser.version}"
                }
                NeonPrimaryButton(
                    text = primaryLabel,
                    onClick = onPlayOrInstallBedrock,
                    enabled = !state.syncProgress.active,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                // Secondary Bedrock Controls: Google Play direct installer + Add Server / APK import
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val gplayLabel = if (state.googlePlayAccount != null) {
                        "▶ Google Play (${state.playStoreLatestVersion.ifBlank { "Установить" }})"
                    } else {
                        "▶ Войти в Google Play"
                    }
                    NeonSecondaryButton(
                        text = gplayLabel,
                        onClick = {
                            if (state.googlePlayAccount != null) onDownloadFromGooglePlay()
                            else onOpenGooglePlayAuth()
                        },
                        accentBorder = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (installed.installed) {
                        NeonSecondaryButton(
                            text = "+ Добавить сервер",
                            onClick = onAddServerToBedrock,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        NeonSecondaryButton(
                            text = "📦 .APK / .APKS",
                            onClick = onImportLocalApk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeonSecondaryButton(
                        text = "◈ Выбрать маршрут (RU / EU)",
                        onClick = onOpenServers,
                        modifier = Modifier.weight(1f)
                    )
                    if (installed.installed) {
                        NeonSecondaryButton(
                            text = "⬇ APK ${selectedVer?.version ?: ""}",
                            onClick = onDownloadSelectedBedrock
                        )
                    } else {
                        NeonSecondaryButton(
                            text = "⚙ Play Аккаунт",
                            onClick = onOpenGooglePlayAuth
                        )
                    }
                }
            }
        }

        // Compatibility notice if installed Bedrock differs from live Geyser (now detects 26.5x vs 26.6x NetherNet break!)
        if (installed.installed && !state.isBedrockCompatible && geyser.online) {
            item {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Несовпадение версии Bedrock (${geyser.version})",
                                color = palette.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Установлено: ${installed.versionName} • Сервер Geyser: ${geyser.version} (${geyser.transport}). Несовместимость версий вызывает вылеты.",
                                color = palette.textDim,
                                fontSize = 11.sp
                            )
                        }
                        NeonSecondaryButton(
                            text = "Обновить",
                            onClick = {
                                if (state.googlePlayAccount != null) onDownloadFromGooglePlay()
                                else onDownloadSelectedBedrock()
                            },
                            accentBorder = true
                        )
                    }
                }
            }
        }

        // Quick LesonPack & Shaders Card right on PlayScreen
        item {
            val lp = state.lesonPackStatus
            val lpSizeStr = if (lp.sizeBytes > 0) String.format("%.1f МБ", lp.sizeBytes / (1024f * 1024f)) else "~2.6 МБ"
            val lpBadge = when {
                lp.downloaded && lp.upToDate -> "АКТУАЛЕН ✓"
                lp.downloaded -> "ЕСТЬ ОБНОВЛЕНИЕ"
                else -> "НЕ ЗАГРУЖЕН"
            }
            val lpBadgeColor = when {
                lp.downloaded && lp.upToDate -> palette.success
                lp.downloaded -> palette.primary
                else -> palette.accent
            }

            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LesonPack (Текстуры и 3D-модели)",
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Официальный ресурспак сервера ($lpSizeStr) • Сборка .mcpack + PBR",
                            color = palette.textDim,
                            fontSize = 11.sp
                        )
                    }
                    BadgePill(text = lpBadge, color = lpBadgeColor)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeonPrimaryButton(
                        text = if (lp.downloaded && lp.upToDate) "✓ LESONPACK АКТУАЛЕН • ПАКИ" else "⬇ ЗАГРУЗИТЬ LESONPACK",
                        onClick = {
                            if (lp.downloaded && lp.upToDate) onOpenPacksAndShaders()
                            else onDownloadLesonPack()
                        },
                        enabled = !state.syncProgress.active,
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = "🎨 Шейдеры / Паки",
                        onClick = onOpenPacksAndShaders,
                        accentBorder = true
                    )
                }
            }
        }

        // Latest News Strip Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Последние новости сайта",
                    color = palette.text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                NeonSecondaryButton(text = "Все новости →", onClick = onOpenAllNews)
            }
        }

        if (state.news.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = "Загрузка новостей с leson-os.online...",
                        color = palette.textDim,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(state.news.take(3)) { item ->
                NewsCardCompact(item = item, onClick = { onOpenUrl(item.link) })
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun MetaChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentColor: Color = Color.White
) {
    val palette = LocalLesonPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x0BFFFFFF))
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = palette.textMute,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )
        Text(
            text = value,
            color = accentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun NewsCardCompact(item: NewsItem, onClick: () -> Unit) {
    val palette = LocalLesonPalette.current
    GlassCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BadgePill(text = item.tag.uppercase(), color = palette.accent)
            if (item.date.isNotBlank()) {
                Text(
                    text = item.date.take(16),
                    color = palette.textMute,
                    fontSize = 10.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            color = palette.text,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            lineHeight = 20.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = item.body,
            color = palette.textDim,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
