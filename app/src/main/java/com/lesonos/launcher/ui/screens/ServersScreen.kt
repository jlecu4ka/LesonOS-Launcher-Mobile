package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.components.StatusDot
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@Composable
fun ServersScreen(
    state: LauncherUiState,
    onSelectServer: (String) -> Unit,
    onAddServerToBedrock: (DistroServer) -> Unit,
    onRefreshDistro: () -> Unit,
    onCopyAddress: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    val activeId = state.activeServer.id
    val geyser = state.geyserStatus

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
                        text = "Bedrock GeyserMC • Актуальная версия: ${geyser.version} (порт 19132)",
                        color = palette.textDim,
                        fontSize = 12.sp
                    )
                }
                NeonSecondaryButton(text = "↻ Обновить", onClick = onRefreshDistro)
            }
        }

        // Strictly ONLY the 2 official LesonOS domains (RU & EU/Global) over Geyser :19132
        items(state.servers, key = { it.id }) { srv ->
            val selected = srv.id == activeId
            val cleanDesc = srv.description
                .replace("(MC 26.3 + Fabric)", "(Bedrock / GeyserMC :19132)")
                .ifBlank { "Единая сеть LesonOS-MC: Vanilla+, Анархия, Хаб, GunGame и Мини-игры через GeyserMC." }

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
                        StatusDot(online = geyser.online || state.serverStatus.online)
                        Text(
                            text = srv.name,
                            color = palette.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    BadgePill(
                        text = "BEDROCK ${geyser.version}",
                        color = if (selected) palette.primary else palette.accent
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = cleanDesc,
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
                        text = "🌐 ${srv.address}  •  Порт: ${srv.bedrockPort}",
                        color = palette.accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (selected) {
                        BadgePill(text = "ВЫБРАН", color = palette.success)
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonPrimaryButton(
                        text = "+ В BEDROCK",
                        onClick = { onAddServerToBedrock(srv) },
                        modifier = Modifier.weight(1f)
                    )
                    NeonSecondaryButton(
                        text = if (selected) "✓ Выбран" else "Выбрать",
                        onClick = { onSelectServer(srv.id) },
                        accentBorder = selected
                    )
                    NeonSecondaryButton(
                        text = "IP",
                        onClick = { onCopyAddress("${srv.address}:${srv.bedrockPort}") }
                    )
                }
            }
        }

        // GeyserMC Connection Tip Card
        item {
            GlassCard {
                Text(
                    text = "Как подключиться с телефона / планшета",
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "1. Установите актуальную версию Minecraft Bedrock (${geyser.version}) на вкладке «Играть».\n" +
                        "2. Нажмите «+ В BEDROCK» выше — сервер автоматически добавится в список «Серверы».\n" +
                        "3. Или добавьте вручную: Адрес leson-os.online (или eu.leson-os.online), Порт 19132.",
                    color = palette.textDim,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}
