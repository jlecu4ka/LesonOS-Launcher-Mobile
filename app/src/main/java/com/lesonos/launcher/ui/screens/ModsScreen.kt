package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.engine.CatalogModEntry
import com.lesonos.launcher.engine.InstalledBedrockMod
import com.lesonos.launcher.engine.ModsManager
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@Composable
fun ModsScreen(
    state: LauncherUiState,
    onToggleMod: (String, Boolean) -> Unit,
    onDeleteMod: (String) -> Unit,
    onImportLocalMod: () -> Unit,
    onInstallGitHubMod: (repo: String, name: String) -> Unit,
    onOpenAddonInBedrock: (InstalledBedrockMod) -> Unit
) {
    val palette = LocalLesonPalette.current
    var repoInput by remember { mutableStateOf("") }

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
                        text = "Моды и аддоны",
                        color = palette.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Управление .so / .levipack модами и .mcpack аддонами (как в LeviLauncher)",
                        color = palette.textDim,
                        fontSize = 11.sp
                    )
                }
                NeonSecondaryButton(
                    text = "+ Файл",
                    onClick = onImportLocalMod,
                    accentBorder = true
                )
            }
        }

        // Quick GitHub repo installer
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

        // Installed mods section
        item {
            Text(
                text = "УСТАНОВЛЕННЫЕ (${state.installedMods.size})",
                color = palette.textMute,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
        }

        if (state.installedMods.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = "Моды ещё не добавлены. Импортируйте .so / .levipack / .mcpack с телефона или установите из каталога ниже.",
                        color = palette.textDim,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        } else {
            items(state.installedMods, key = { it.id }) { mod ->
                InstalledModCard(
                    mod = mod,
                    onToggle = { enabled -> onToggleMod(mod.id, enabled) },
                    onOpenAddon = { onOpenAddonInBedrock(mod) },
                    onDelete = { onDeleteMod(mod.id) }
                )
            }
        }

        // Curated LeviLauncher / LeviLamina catalog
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
