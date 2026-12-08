package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lesonos.launcher.data.api.LesonApiClient
import com.lesonos.launcher.data.model.AccountType
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.components.SkinPreviewCard
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import java.net.URLEncoder

@Composable
fun ProfileScreen(
    state: LauncherUiState,
    onOpenAuth: () -> Unit,
    onRefreshProfile: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    val acc = state.selectedAccount
    val nick = acc?.displayName ?: "Гость"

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
                        text = "Профиль игрока",
                        color = palette.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Синхронизировано с leson-os.online",
                        color = palette.accent,
                        fontSize = 12.sp
                    )
                }
                NeonSecondaryButton(
                    text = if (acc == null) "Войти" else "⇄ Аккаунт",
                    onClick = onOpenAuth,
                    accentBorder = true
                )
            }
        }

        // Player Summary Card
        item {
            GlassCard(highlighted = acc != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = acc?.avatar ?: LesonApiClient.avatarUrl("Steve"),
                        contentDescription = nick,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0C0E18))
                            .border(2.dp, palette.borderPrimary, RoundedCornerShape(16.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = nick,
                                color = palette.text,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            BadgePill(
                                text = (acc?.rank ?: "ГОСТЬ").uppercase(),
                                color = palette.primary
                            )
                        }
                        if (acc != null) {
                            Text(
                                text = "UUID: ${acc.uuid.take(18)}…  •  ${if (acc.type == AccountType.MICROSOFT) "Microsoft / Xbox" else "LesonOS v3"}",
                                color = palette.textMute,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        } else {
                            Text(
                                text = "Войдите через leson-os.online (2FA) или Microsoft",
                                color = palette.textDim,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatBox(
                        label = "БАЛАНС LECOIN",
                        value = if (acc?.type == AccountType.LESONOS) "💎 ${acc.coins} LC" else "—",
                        accent = Color(0xFFFFD180),
                        modifier = Modifier.weight(1f)
                    )
                    val actValue = when {
                        acc == null -> "—"
                        state.activityStats.available && state.activityStats.rankPos != null ->
                            "⚡ ${state.activityStats.points} (#${state.activityStats.rankPos})"
                        state.activityStats.available -> "⚡ ${state.activityStats.points}"
                        else -> "⚡ На сайте"
                    }
                    StatBox(
                        label = "АКТИВНОСТЬ",
                        value = actValue,
                        accent = Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (acc == null) {
                    Spacer(Modifier.height(14.dp))
                    NeonPrimaryButton(
                        text = "ВОЙТИ В КАБИНЕТ LESONOS",
                        onClick = onOpenAuth,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "ℹ Аккаунт в лаунчере отвечает только за отображение профиля, скина, баланса LeCoin и активности. В самой игре Minecraft Bedrock ник задаётся вашим аккаунтом Microsoft / Xbox Live (вход под произвольным ником из лаунчера невозможен).",
                    color = palette.textMute,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }

        // Interactive 2D / 3D Skin Viewer
        item {
            SkinPreviewCard(
                skinBitmap = state.skinBitmap,
                username = nick,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Ecosystem Quick Links (Clean Bedrock / Web actions — no Java Iris clutter)
        item {
            GlassCard {
                Text(
                    text = "Экосистема LesonOS-MC",
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                val encNick = URLEncoder.encode(acc?.displayName ?: "", "UTF-8")
                val profileUrl = if (encNick.isNotBlank()) {
                    "https://leson-os.online/#profile?u=$encNick"
                } else "https://leson-os.online/#profile"

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonPrimaryButton(
                            text = "🌐 ПРОФИЛЬ НА САЙТЕ",
                            onClick = { onOpenUrl(profileUrl) },
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "↻ Обновить",
                            onClick = onRefreshProfile
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonSecondaryButton(
                            text = "💎 Магазин и донат",
                            onClick = { onOpenUrl("https://leson-os.online/#donate") },
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "🎁 Кейсы и рулетка",
                            onClick = { onOpenUrl("https://leson-os.online/#cases") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonSecondaryButton(
                            text = "👕 Сменить скин на сайте",
                            onClick = { onOpenUrl(profileUrl) },
                            accentBorder = true,
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "💬 Fluxer",
                            onClick = { onOpenUrl("https://lesonos-fluxer.duckdns.org/invite/WjCOTgWq") }
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun StatBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalLesonPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x0DFFFFFF))
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Text(
            text = label,
            color = palette.textMute,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
