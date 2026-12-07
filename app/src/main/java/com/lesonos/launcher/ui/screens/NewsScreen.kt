package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lesonos.launcher.data.model.NewsItem
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GlassCard
import com.lesonos.launcher.ui.components.NeonPrimaryButton
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@Composable
fun NewsScreen(
    state: LauncherUiState,
    onRefreshNews: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    var selectedArticle by remember { mutableStateOf<NewsItem?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Новости LesonOS-MC",
                        color = palette.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "RSS лента leson-os.online/launcher/rss.xml",
                        color = palette.textDim,
                        fontSize = 11.sp
                    )
                }
                NeonSecondaryButton(text = "↻ Обновить", onClick = onRefreshNews)
            }
        }

        if (state.news.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = "Новости пока не загружены. Нажмите «Обновить».",
                        color = palette.textDim,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(state.news) { article ->
                NewsCardCompact(
                    item = article,
                    onClick = { selectedArticle = article }
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    selectedArticle?.let { art ->
        Dialog(onDismissRequest = { selectedArticle = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xF5121218))
                    .border(1.dp, palette.borderPrimary, RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BadgePill(text = art.tag.uppercase(), color = palette.accent)
                        Text(text = art.date.take(16), color = palette.textMute, fontSize = 11.sp)
                    }
                    Text(
                        text = art.title,
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 23.sp
                    )
                    Text(
                        text = art.body,
                        color = palette.textDim,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NeonPrimaryButton(
                            text = "ОТКРЫТЬ НА САЙТЕ",
                            onClick = {
                                selectedArticle = null
                                onOpenUrl(art.link)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        NeonSecondaryButton(
                            text = "Закрыть",
                            onClick = { selectedArticle = null }
                        )
                    }
                }
            }
        }
    }
}
