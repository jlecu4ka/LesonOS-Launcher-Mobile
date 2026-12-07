package com.lesonos.launcher.data.store

import com.lesonos.launcher.data.model.LogEntry
import com.lesonos.launcher.data.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LauncherLogger {
    private const val MAX_ENTRIES = 600
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _logs = MutableStateFlow<List<LogEntry>>(
        listOf(
            LogEntry(
                timestamp = now(),
                level = LogLevel.INFO,
                tag = "LesonOS",
                message = "LesonOS Launcher Mobile готов к работе (Bedrock Edition + GeyserMC)."
            )
        )
    )
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private fun now(): String = synchronized(fmt) { fmt.format(Date()) }

    fun log(level: LogLevel, tag: String, message: String) {
        val entry = LogEntry(now(), level, tag, message)
        _logs.update { current ->
            val next = current + entry
            if (next.size > MAX_ENTRIES) next.takeLast(MAX_ENTRIES - 50) else next
        }
    }

    fun info(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun success(tag: String, message: String) = log(LogLevel.SUCCESS, tag, message)
    fun warn(tag: String, message: String) = log(LogLevel.WARN, tag, message)
    fun error(tag: String, message: String) = log(LogLevel.ERROR, tag, message)

    fun clear() {
        _logs.value = listOf(
            LogEntry(now(), LogLevel.INFO, "LesonOS", "Консоль очищена.")
        )
    }

    fun exportText(): String = _logs.value.joinToString("\n") {
        "[${it.timestamp}] [${it.level.name}/${it.tag}] ${it.message}"
    }
}
