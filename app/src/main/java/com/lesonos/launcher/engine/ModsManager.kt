package com.lesonos.launcher.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@Serializable
data class InstalledBedrockMod(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val fileName: String,
    val kind: String = "native", // "native" (.so/.levipack) | "addon" (.mcpack/.mcaddon/.mcworld)
    val enabled: Boolean = true,
    val version: String = "",
    val sourceRepo: String = "",
    val sizeBytes: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

data class CatalogModEntry(
    val id: String,
    val name: String,
    val repo: String,
    val summary: String,
    val tag: String
)

/**
 * Manages Bedrock native mods (.so / .levipack) and addons (.mcpack / .mcaddon / .mcworld)
 * in the style of LeviLauncher-Android:
 * - Toggle mods ON/OFF (.so <-> .so.disabled)
 * - Import local mod files from storage
 * - Install directly from GitHub Releases (owner/repo) or curated catalog
 * - Send .mcpack/.mcaddon/.mcworld directly into installed Minecraft Bedrock
 */
class ModsManager(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    val modsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "bedrock_mods").apply {
            if (!exists()) mkdirs()
        }

    private val registryFile: File
        get() = File(modsDir, "mods_registry.json")

    companion object {
        val CURATED_MODS = listOf(
            CatalogModEntry(
                id = "bedrocktools",
                name = "BedrockTools",
                repo = "QYCottage/BedrockTools",
                summary = "No Disconnect в фоне, Fullbright, Motion Blur, Waypoints, Ping и DirectionHUD.",
                tag = "Набор утилит"
            ),
            CatalogModEntry(
                id = "fastreconnect",
                name = "FastReconnect",
                repo = "seetch/FastReconnect",
                summary = "Автоматическое переподключение к последнему серверу после кика или обрыва.",
                tag = "Сеть / Реконнект"
            ),
            CatalogModEntry(
                id = "fpsunlocker",
                name = "FPSUnlocker",
                repo = "RadiantByte/FPSUnlocker",
                summary = "Отключает VSync и снимает ограничение FPS в Minecraft Bedrock.",
                tag = "Производительность"
            ),
            CatalogModEntry(
                id = "javachat",
                name = "JavaChat",
                repo = "sh-ayu/JavaChat",
                summary = "Компактный чат и строка ввода в стиле Minecraft Java Edition.",
                tag = "Интерфейс"
            )
        )
    }

    fun listMods(): List<InstalledBedrockMod> {
        val registered = loadRegistry().toMutableList()
        val diskFiles = modsDir.listFiles()?.filter {
            it.isFile && it.name != "mods_registry.json" && !it.name.endsWith(".part")
        }.orEmpty()

        val knownNames = registered.map { baseName(it.fileName) }.toMutableSet()
        var changed = false

        // Sync existing entries with disk state
        val synced = registered.mapNotNull { mod ->
            val base = baseName(mod.fileName)
            val enabledFile = File(modsDir, base)
            val disabledFile = File(modsDir, "$base.disabled")
            when {
                enabledFile.exists() -> mod.copy(fileName = enabledFile.name, enabled = true, sizeBytes = enabledFile.length())
                disabledFile.exists() -> mod.copy(fileName = disabledFile.name, enabled = false, sizeBytes = disabledFile.length())
                else -> {
                    changed = true
                    null
                }
            }
        }.toMutableList()

        // Register any manually placed mod files
        for (f in diskFiles) {
            val base = baseName(f.name)
            if (base !in knownNames && isSupportedModFile(base)) {
                knownNames += base
                val enabled = !f.name.endsWith(".disabled", ignoreCase = true)
                synced += InstalledBedrockMod(
                    name = base.substringBeforeLast('.').removePrefix("lib"),
                    fileName = f.name,
                    kind = detectKind(base),
                    enabled = enabled,
                    sizeBytes = f.length()
                )
                changed = true
            }
        }

        if (changed) saveRegistry(synced)
        return synced.sortedByDescending { it.addedAt }
    }

    fun toggleMod(modId: String, enable: Boolean): List<InstalledBedrockMod> {
        val list = listMods().toMutableList()
        val idx = list.indexOfFirst { it.id == modId }
        if (idx < 0) return list

        val mod = list[idx]
        val base = baseName(mod.fileName)
        val enabledFile = File(modsDir, base)
        val disabledFile = File(modsDir, "$base.disabled")

        val ok = if (enable) {
            if (disabledFile.exists()) disabledFile.renameTo(enabledFile) else enabledFile.exists()
        } else {
            if (enabledFile.exists()) enabledFile.renameTo(disabledFile) else disabledFile.exists()
        }

        if (ok) {
            val targetName = if (enable) base else "$base.disabled"
            list[idx] = mod.copy(fileName = targetName, enabled = enable)
            saveRegistry(list)
            LauncherLogger.info("Mods", "Мод ${mod.name}: ${if (enable) "ВКЛ" else "ВЫКЛ"}")
        }
        return list
    }

    fun deleteMod(modId: String): List<InstalledBedrockMod> {
        val list = listMods().toMutableList()
        val idx = list.indexOfFirst { it.id == modId }
        if (idx < 0) return list
        val mod = list[idx]
        val base = baseName(mod.fileName)
        File(modsDir, base).delete()
        File(modsDir, "$base.disabled").delete()
        list.removeAt(idx)
        saveRegistry(list)
        LauncherLogger.info("Mods", "Удалён мод: ${mod.name}")
        return list
    }

    suspend fun importLocalMod(uri: Uri): InstalledBedrockMod? = withContext(Dispatchers.IO) {
        val displayName = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        } ?: "mod_${System.currentTimeMillis()}.so"

        val clean = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(modsDir, clean)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: return@withContext null

        val entry = InstalledBedrockMod(
            name = clean.substringBeforeLast('.').removePrefix("lib"),
            fileName = clean,
            kind = detectKind(clean),
            enabled = true,
            sizeBytes = dest.length()
        )
        val updated = listMods().filterNot { baseName(it.fileName) == clean } + entry
        saveRegistry(updated)
        LauncherLogger.success("Mods", "Импортирован мод: ${entry.name} (${dest.name})")
        entry
    }

    /**
     * Installs the latest release asset (.levipack, .so, .mcpack, .mcaddon, or .zip) from a GitHub repo.
     * Accepts "owner/repo", "owner repo", or "https://github.com/owner/repo".
     */
    suspend fun installFromGitHub(
        repoInput: String,
        displayNameOverride: String = ""
    ): Result<InstalledBedrockMod> = withContext(Dispatchers.IO) {
        runCatching {
            val repo = normalizeRepo(repoInput)
                ?: throw IllegalArgumentException("Укажите репозиторий в формате owner/repo (например QYCottage/BedrockTools)")

            val apiReq = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LesonOS-Launcher-Mobile")
                .build()

            val (tag, assetName, assetUrl) = httpClient.newCall(apiReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Релиз $repo недоступен (HTTP ${resp.code})")
                }
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val tagName = obj["tag_name"]?.jsonPrimitive?.content.orEmpty()
                val assets = obj["assets"]?.jsonArray.orEmpty().map { it.jsonObject }

                val chosen = assets.firstOrNull { a ->
                    val n = a["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    n.endsWith(".levipack")
                } ?: assets.firstOrNull { a ->
                    val n = a["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    n.endsWith(".so") && (n.contains("arm64") || !n.contains("x86"))
                } ?: assets.firstOrNull { a ->
                    val n = a["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    n.endsWith(".mcpack") || n.endsWith(".mcaddon") || n.endsWith(".zip")
                } ?: throw IllegalStateException("В последнем релизе $repo нет файлов .levipack / .so / .mcpack")

                Triple(
                    tagName,
                    chosen["name"]?.jsonPrimitive?.content.orEmpty(),
                    chosen["browser_download_url"]?.jsonPrimitive?.content.orEmpty()
                )
            }

            val cleanName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(modsDir, cleanName)
            val tmp = File(modsDir, "$cleanName.part")

            val dlReq = Request.Builder()
                .url(assetUrl)
                .header("User-Agent", "LesonOS-Launcher-Mobile")
                .build()

            httpClient.newCall(dlReq).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Ошибка скачивания $assetName (HTTP ${resp.code})")
                resp.body?.byteStream()?.use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Пустой ответ при загрузке $assetName")
            }

            // Remove old disabled copy if updating
            File(modsDir, "$cleanName.disabled").delete()
            if (dest.exists()) dest.delete()
            tmp.renameTo(dest)

            val modName = displayNameOverride.ifBlank { repo.substringAfter('/') }
            val entry = InstalledBedrockMod(
                name = modName,
                fileName = cleanName,
                kind = detectKind(cleanName),
                enabled = true,
                version = tag,
                sourceRepo = repo,
                sizeBytes = dest.length()
            )
            val updated = listMods().filterNot {
                baseName(it.fileName) == cleanName || (it.sourceRepo.equals(repo, true) && repo.isNotBlank())
            } + entry
            saveRegistry(updated)
            LauncherLogger.success("Mods", "Установлен мод $modName $tag ($cleanName)")
            entry
        }
    }

    /**
     * Sends .mcpack / .mcaddon / .mcworld directly to installed Minecraft Bedrock Edition.
     */
    fun openAddonInBedrock(mod: InstalledBedrockMod): Boolean {
        val file = File(modsDir, mod.fileName)
        if (!file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/octet-stream")
                setPackage(BedrockManager.PKG_BEDROCK)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            LauncherLogger.success("Mods", "Передан аддон/пак в Bedrock: ${mod.fileName}")
            true
        }.getOrElse {
            LauncherLogger.warn("Mods", "Не удалось открыть ${mod.fileName} в Bedrock: ${it.message}")
            false
        }
    }

    private fun baseName(fileName: String): String =
        fileName.removeSuffix(".disabled").removeSuffix(".DISABLED")

    private fun isSupportedModFile(name: String): Boolean {
        val l = name.lowercase()
        return l.endsWith(".so") || l.endsWith(".levipack") ||
            l.endsWith(".mcpack") || l.endsWith(".mcaddon") ||
            l.endsWith(".mcworld") || l.endsWith(".zip")
    }

    private fun detectKind(name: String): String {
        val l = name.lowercase()
        return if (l.endsWith(".mcpack") || l.endsWith(".mcaddon") || l.endsWith(".mcworld")) "addon" else "native"
    }

    private fun normalizeRepo(raw: String): String? {
        val clean = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
            .replace(Regex("\\s+"), "/")
        val parts = clean.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else null
    }

    private fun loadRegistry(): List<InstalledBedrockMod> {
        if (!registryFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<InstalledBedrockMod>>(registryFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun saveRegistry(list: List<InstalledBedrockMod>) {
        runCatching { registryFile.writeText(json.encodeToString(list)) }
    }
}
