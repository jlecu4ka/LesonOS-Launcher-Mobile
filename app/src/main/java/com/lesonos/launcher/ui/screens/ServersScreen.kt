package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.components.StatusDot
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServersScreen(
    state: LauncherUiState,
    onSelectServer: (String) -> Unit,
    onRefreshDistro: () -> Unit,
    onLaunchBedrock: () -> Unit,
    onCopyAddress: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    val activeId = state.activeServer.id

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
                        text = "Сервера LesonOS-MC",
                        color = palette.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Только MC 26.3 Fabric (distribution.json v${state.distroVersion})",
                        color = palette.textDim,
                        fontSize = 12.sp
                    )
                }
                NeonSecondaryButton(text = "↻ Обновить", onClick = onRefreshDistro)
            }
        }

        // Strictly ONLY the 2 official domains: leson-os.online (RU) & eu.leson-os.online (EU/Global)
        items(state.servers, key = { it.id }) { srv ->
            val selected = srv.id == activeId
            val mods = srv.modules.filter { it.type.equals("FabricMod", ignoreCase = true) }

            GlassCard(
                highlighted = selected,
                onClick = { onSelectServer(srv.id) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        StatusDot(online = state.serverStatus.online)
                        Text(
                            text = srv.name,
                            color = palette.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    BadgePill(
                        text = "MC ${srv.minecraftVersion}",
                        color = if (selected) palette.primary else palette.accent
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = srv.description,
                    color = palette.textDim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🌐 ${srv.address}  •  Java ${srv.javaOptions.suggestedMajor}+",
                        color = palette.accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (selected) {
                        BadgePill(text = "ВЫБРАН", color = palette.success)
                    }
                }

                if (mods.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        mods.forEach { mod ->
                            BadgePill(
                                text = mod.name.ifBlank { mod.id.substringAfter(':').substringBefore(':') },
                                color = palette.accent2
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonSecondaryButton(
                        text = if (selected) "✓ Активный маршрут" else "Выбрать этот сервер",
                        onClick = { onSelectServer(srv.id) },
                        accentBorder = selected,
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = "Копировать IP",
                        onClick = { onCopyAddress(srv.address) }
                    )
                }
            }
        }

        // Bedrock fallback card (Geyser :19132)
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Запасной вход: Bedrock Edition",
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    BadgePill(
                        text = if (state.bedrockInstalled) "УСТАНОВЛЕН" else "GEYSER :19132",
                        color = palette.success
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Если на устройстве слабый GPU для Java Edition — заходи на тот же мир LesonOS-MC через GeyserMC напрямую в Minecraft Bedrock.",
                    color = palette.textDim,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Адрес: leson-os.online  •  Порт: 19132",
                    color = palette.accent,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonPrimaryButton(
                        text = "⚡ ОТКРЫТЬ В BEDROCK",
                        onClick = onLaunchBedrock,
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = "IP",
                        onClick = { onCopyAddress("leson-os.online:19132") }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}
