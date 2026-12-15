package com.lesonos.launcher.ui.screens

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.data.model.BedrockGraphicsConfig
import com.lesonos.launcher.data.model.BedrockPackItem
import com.lesonos.launcher.engine.CatalogModEntry
import com.lesonos.launcher.engine.InstalledBedrockMod
import com.lesonos.launcher.engine.ModsManager
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModsScreen(
    state: LauncherUiState,
    // LesonPack + Bedrock Shaders/ResourcePacks + Pre-Game Graphics
    onDownloadLesonPack: () -> Unit,
    onImportLesonPackToBedrock: () -> Unit,
    onClearLesonPackCache: () -> Unit,
    onImportBedrockPack: () -> Unit,
    onToggleBedrockPack: (String, Boolean) -> Unit,
    onMoveBedrockPack: (String, Int) -> Unit,
    onDeleteBedrockPack: (BedrockPackItem) -> Unit,
    onSendPackToBedrock: (BedrockPackItem) -> Unit,
    onUpdateBedrockGraphics: ((BedrockGraphicsConfig) -> BedrockGraphicsConfig) -> Unit,
    onLinkMojangFolder: () -> Unit,
    onApplyPreGameConfig: () -> Unit,
    // Existing Bedrock .so / GitHub Mods
    onToggleMod: (String, Boolean) -> Unit,
    onDeleteMod: (String) -> Unit,
    onImportLocalMod: () -> Unit,
    onInstallGitHubMod: (repo: String, name: String) -> Unit,
    onOpenAddonInBedrock: (InstalledBedrockMod) -> Unit
) {
    val palette = LocalLesonPalette.current
    var repoInput by remember { mutableStateOf("") }
    val gfx = state.settings.bedrockGraphics
    val lp = state.lesonPackStatus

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Паки, Шейдеры и Моды",
                        color = palette.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "LesonPack, шейдеры PBR / Vibrant Visuals и настройки до запуска Bedrock",
                        color = palette.textDim,
                        fontSize = 11.sp
                    )
                }
                NeonSecondaryButton(
                    text = "+ Шейдер/Пак",
                    onClick = onImportBedrockPack,
                    accentBorder = true
                )
            }
        }

        // === 1. OFFICIAL LESONPACK CARD ===
        item {
            val lpSize = if (lp.sizeBytes > 0) String.format("%.2f МБ", lp.sizeBytes / (1024f * 1024f)) else "~2.6 МБ"
            GlassCard(highlighted = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Официальный LesonPack",
                            color = palette.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "leson-os.online/pack/lesonpack.zip → Bedrock .mcpack ($lpSize)",
                            color = palette.textDim,
                            fontSize = 11.sp
                        )
                    }
                    BadgePill(
                        text = when {
                            lp.downloaded && lp.upToDate -> "АКТУАЛЕН ✓"
                            lp.downloaded -> "ОБНОВИТЬ"
                            else -> "СКАЧАТЬ"
                        },
                        color = if (lp.downloaded && lp.upToDate) palette.success else palette.primary
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Скачивание НЕ запускает игру. Каждое обновление получает новый ID, чтобы в Bedrock не было ошибки «Набор уже существует» (при необходимости удалите старую копию в Настройках игры → Хранилище)." +
                        if (lp.remoteSha1.isNotBlank()) " SHA-1: ${lp.remoteSha1.take(8)}" else "",
                    color = palette.textDim,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(10.dp))
                NeonPrimaryButton(
                    text = if (state.syncProgress.active) "⏳ ЗАГРУЗКА LESONPACK..."
                    else if (lp.downloaded) "🔄 ОБНОВИТЬ / ПЕРЕСОБРАТЬ LESONPACK"
                    else "⬇ СКАЧАТЬ LESONPACK",
                    onClick = onDownloadLesonPack,
                    enabled = !state.syncProgress.active,
                    modifier = Modifier.fillMaxWidth()
                )
                if (lp.downloaded) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonSecondaryButton(
                            text = "📦 Импорт в Bedrock ↗",
                            onClick = onImportLesonPackToBedrock,
                            accentBorder = true,
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "🗑 Очистить кэш",
                            onClick = onClearLesonPackCache
                        )
                    }
                }
            }
        }

        // === 2. RESOURCE PACKS & BEDROCK SHADERS LIBRARY ===
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "РЕСУРСПАКИ И ШЕЙДЕРЫ (${state.bedrockPacks.size})",
                    color = palette.textMute,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "+ .mcpack / .zip",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clickable(onClick = onImportBedrockPack)
                        .padding(start = 8.dp)
                )
            }
        }

        if (state.bedrockPacks.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = "Нажмите «Скачать LesonPack» выше или добавьте свои шейдеры (Vibrant Visuals / Deferred PBR) и текстурпаки в формате .mcpack / .mcaddon / .zip.",
                        color = palette.textDim,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        } else {
            items(state.bedrockPacks, key = { it.filePath }) { pack ->
                BedrockPackCard(
                    pack = pack,
                    onToggle = { en -> onToggleBedrockPack(pack.id, en) },
                    onMoveUp = { onMoveBedrockPack(pack.id, -1) },
                    onMoveDown = { onMoveBedrockPack(pack.id, +1) },
                    onSendToBedrock = { onSendPackToBedrock(pack) },
                    onDelete = { onDeleteBedrockPack(pack) }
                )
            }
        }

        // === 3. PRE-GAME BEDROCK GRAPHICS & SHADERS SETTINGS (options.txt) ===
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Графика и Шейдеры до игры",
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Преднастройка options.txt и global_resource_packs.json",
                            color = palette.textDim,
                            fontSize = 11.sp
                        )
                    }
                    BadgePill(
                        text = if (state.mojangFolderConnected) "COM.MOJANG ✓" else "ТОЛЬКО .MCPACK",
                        color = if (state.mojangFolderConnected) palette.success else palette.accent
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text("Режим рендера / Шейдеры:", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GfxChoiceChip("Простая (FPS)", gfx.graphicsMode == 0, Modifier.weight(1f)) {
                        onUpdateBedrockGraphics { it.copy(graphicsMode = 0, fancyGraphics = false) }
                    }
                    GfxChoiceChip("Красивая", gfx.graphicsMode == 1, Modifier.weight(1f)) {
                        onUpdateBedrockGraphics { it.copy(graphicsMode = 1, fancyGraphics = true) }
                    }
                    GfxChoiceChip("Шейдеры PBR", gfx.graphicsMode == 2, Modifier.weight(1f)) {
                        onUpdateBedrockGraphics { it.copy(graphicsMode = 2, fancyGraphics = true, fancySkies = true) }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Дальность прорисовки: ${gfx.viewDistanceChunks} чанков",
                    color = palette.textDim,
                    fontSize = 12.sp
                )
                Slider(
                    value = gfx.viewDistanceChunks.coerceIn(6, 24).toFloat(),
                    onValueChange = { v ->
                        onUpdateBedrockGraphics { it.copy(viewDistanceChunks = v.roundToInt()) }
                    },
                    valueRange = 6f..24f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.primary,
                        activeTrackColor = palette.primary,
                        inactiveTrackColor = Color(0x22FFFFFF)
                    )
                )

                Text("Лимит FPS:", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(30 to "30", 60 to "60", 90 to "90", 120 to "120", 0 to "Без лимита").forEach { (fps, lbl) ->
                        GfxChoiceChip(lbl, gfx.maxFps == fps) {
                            onUpdateBedrockGraphics { it.copy(maxFps = fps) }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Сглаживание MSAA:", color = palette.textMute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "Выкл (1x)", 2 to "2x", 4 to "4x").forEach { (msaa, lbl) ->
                        GfxChoiceChip(lbl, gfx.msaaLevel == msaa) {
                            onUpdateBedrockGraphics { it.copy(msaaLevel = msaa) }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                PackToggleRow("Мягкое освещение", gfx.smoothLighting) { c ->
                    onUpdateBedrockGraphics { it.copy(smoothLighting = c) }
                }
                PackToggleRow("Красивое небо и облака", gfx.fancySkies && gfx.renderClouds) { c ->
                    onUpdateBedrockGraphics { it.copy(fancySkies = c, renderClouds = c) }
                }
                PackToggleRow("Детальная графика и прозрачная листва", gfx.fancyGraphics) { c ->
                    onUpdateBedrockGraphics { it.copy(fancyGraphics = c) }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (state.mojangFolderConnected)
                        "Папка games/com.mojang подключена — настройки и порядок паков запишутся прямо до запуска Bedrock (ник игрока не затрагивается)."
                    else
                        "Подключите папку games/com.mojang для прямой записи options.txt до запуска. На Android 14+ система может скрывать Android/data — в этом случае используйте кнопку «В Bedrock ↗» на пакетах (работает везде).",
                    color = palette.textMute,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeonSecondaryButton(
                        text = if (state.mojangFolderConnected) "📁 Сменить папку" else "📁 Папка com.mojang",
                        onClick = onLinkMojangFolder,
                        accentBorder = !state.mojangFolderConnected,
                        modifier = Modifier.weight(1f)
                    )
                    NeonPrimaryButton(
                        text = "✓ ПРИМЕНИТЬ",
                        onClick = onApplyPreGameConfig,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // === 4. EXISTING BEDROCK MODS & GITHUB CATALOG ===
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "МОДЫ .SO / .LEVIPACK (${state.installedMods.size})",
                    color = palette.textMute,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "+ Файл мода",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onImportLocalMod)
                )
            }
        }

        item {
            GlassCard {
                Text(
                    text = "Добавить мод с GitHub",
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("owner/repo или ссылка GitHub") },
                        placeholder = { Text("QYCottage/BedrockTools", color = palette.textMute, fontSize = 11.sp) },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White),
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    NeonPrimaryButton(
                        text = if (state.modsLoading) "..." else "Ставить",
                        enabled = !state.modsLoading && repoInput.isNotBlank(),
                        onClick = {
                            onInstallGitHubMod(repoInput, "")
                            repoInput = ""
                        }
                    )
                }
            }
        }

        if (state.installedMods.isNotEmpty()) {
            items(state.installedMods, key = { it.id }) { mod ->
                InstalledModCard(
                    mod = mod,
                    onToggle = { enabled -> onToggleMod(mod.id, enabled) },
                    onOpenAddon = { onOpenAddonInBedrock(mod) },
                    onDelete = { onDeleteMod(mod.id) }
                )
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "КАТАЛОГ МОДОВ (GITHUB)",
                color = palette.textMute,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
        }

        items(ModsManager.CURATED_MODS, key = { it.id }) { entry ->
            val installed = state.installedMods.firstOrNull {
                it.sourceRepo.equals(entry.repo, ignoreCase = true)
            }
            CatalogModCard(
                entry = entry,
                installedVersion = installed?.version,
                busy = state.modsLoading,
                onInstall = { onInstallGitHubMod(entry.repo, entry.name) }
            )
        }

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun BedrockPackCard(
    pack: BedrockPackItem,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSendToBedrock: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalLesonPalette.current
    GlassCard(highlighted = pack.enabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = pack.name,
                    color = if (pack.enabled) Color.White else palette.textDim,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                BadgePill(
                    text = when {
                        pack.isLesonPack -> "LESONPACK"
                        pack.isShader -> "ШЕЙДЕР PBR"
                        else -> "РЕСУРСПАК"
                    },
                    color = when {
                        pack.isLesonPack -> palette.primary
                        pack.isShader -> palette.accent2
                        else -> palette.accent
                    }
                )
                if (pack.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(pack.description, color = palette.textDim, fontSize = 11.sp, maxLines = 2)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${pack.fileName} • ${(pack.sizeBytes / 1024L).coerceAtLeast(1L)} КБ",
                    color = palette.textMute,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
            Switch(
                checked = pack.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = palette.primary
                )
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NeonSecondaryButton(
                    text = "В Bedrock ↗",
                    onClick = onSendToBedrock,
                    accentBorder = true
                )
                NeonSecondaryButton(text = "↑", onClick = onMoveUp)
                NeonSecondaryButton(text = "↓", onClick = onMoveDown)
            }
            Text(
                text = "Удалить",
                color = palette.danger,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun GfxChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) palette.primary.copy(alpha = 0.22f) else palette.glass)
            .border(1.dp, if (selected) palette.primary else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.textDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PackToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalLesonPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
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

@Composable
private fun InstalledModCard(
    mod: InstalledBedrockMod,
    onToggle: (Boolean) -> Unit,
    onOpenAddon: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalLesonPalette.current
    GlassCard(highlighted = mod.enabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = mod.name,
                        color = if (mod.enabled) Color.White else palette.textDim,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (mod.version.isNotBlank()) {
                        BadgePill(text = mod.version, color = palette.accent)
                    }
                    BadgePill(
                        text = if (mod.kind == "addon") "AD-ON" else ".SO",
                        color = if (mod.enabled) palette.primary else palette.textMute
                    )
                }
                Spacer(Modifier.height(3.dp))
                val sizeKb = (mod.sizeBytes / 1024L).coerceAtLeast(1L)
                Text(
                    text = "${mod.fileName} • ${sizeKb} КБ",
                    color = palette.textMute,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = mod.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = palette.primary
                )
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (mod.kind == "addon") {
                NeonSecondaryButton(
                    text = "Импорт в Bedrock ↗",
                    onClick = onOpenAddon,
                    accentBorder = true
                )
            } else {
                Text(
                    text = if (mod.enabled) "Активен (будет загружен)" else "Отключён (.disabled)",
                    color = if (mod.enabled) palette.success else palette.textMute,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "Удалить",
                color = palette.danger,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun CatalogModCard(
    entry: CatalogModEntry,
    installedVersion: String?,
    busy: Boolean,
    onInstall: () -> Unit
) {
    val palette = LocalLesonPalette.current
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.name,
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    BadgePill(text = entry.tag, color = palette.accent)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = entry.summary,
                    color = palette.textDim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = entry.repo,
                    color = palette.textMute,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
            NeonSecondaryButton(
                text = if (installedVersion != null) "Обновить" else if (busy) "..." else "Скачать",
                onClick = onInstall,
                accentBorder = installedVersion == null
            )
        }
    }
}
