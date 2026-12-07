package com.lesonos.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lesonos.launcher.data.model.LogLevel
import com.lesonos.launcher.data.store.LauncherLogger
import com.lesonos.launcher.ui.components.NeonSecondaryButton
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@Composable
fun ConsoleScreen(
    onCopyLogs: (String) -> Unit
) {
    val palette = LocalLesonPalette.current
    val logs by LauncherLogger.logs.collectAsState()
    var filter by remember { mutableStateOf<LogLevel?>(null) }
    val filtered = remember(logs, filter) {
        if (filter == null) logs else logs.filter { it.level == filter }
    }
    val listState = rememberLazyListState()

    LaunchedEffect(filtered.size) {
        if (filtered.isNotEmpty()) {
            listState.animateScrollToItem(filtered.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Консоль и логи",
                    color = palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Записей: ${filtered.size}",
                    color = palette.textDim,
                    fontSize = 11.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonSecondaryButton(
                    text = "Копировать",
                    onClick = { onCopyLogs(LauncherLogger.exportText()) }
                )
                NeonSecondaryButton(
                    text = "Очистить",
                    onClick = { LauncherLogger.clear() }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("Все", filter == null) { filter = null }
            FilterChip("Инфо", filter == LogLevel.INFO) { filter = LogLevel.INFO }
            FilterChip("Успех", filter == LogLevel.SUCCESS) { filter = LogLevel.SUCCESS }
            FilterChip("Ошибки", filter == LogLevel.ERROR) { filter = LogLevel.ERROR }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xEE08080C))
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .padding(12.dp)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(filtered) { entry ->
                    val color = when (entry.level) {
                        LogLevel.INFO -> Color(0xFFD4D4D8)
                        LogLevel.SUCCESS -> palette.success
                        LogLevel.WARN -> Color(0xFFFBBF24)
                        LogLevel.ERROR -> palette.danger
                    }
                    Text(
                        text = "[${entry.timestamp}] [${entry.tag}] ${entry.message}",
                        color = color,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun FilterChip(label: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) palette.primary.copy(alpha = 0.2f) else palette.glass)
            .border(1.dp, if (active) palette.primary else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) palette.primary else palette.textDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
