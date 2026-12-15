package com.lesonos.launcher.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.lesonos.launcher.data.model.BedrockGraphicsConfig
import com.lesonos.launcher.data.model.BedrockPackItem
import com.lesonos.launcher.data.model.LesonPackStatus
import com.lesonos.launcher.data.model.SyncProgress
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Manages LesonPack, Bedrock resource packs, Vibrant Visuals / Deferred PBR shaders (.mcpack/.mcaddon/.zip),
 * and pre-game Bedrock graphics configuration (options.txt + global_resource_packs.json).
 *
 * NOTE: Never modifies player identity/username in Bedrock (mp_username is untouched).
 */
class BedrockPackManager(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    val packsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "bedrock_packs").apply {
            if (!exists()) mkdirs()
        }

    private val lesonPackMcpackFile: File get() = File(packsDir, "LesonPack.mcpack")
    private val lesonPackShaFile: File get() = File(packsDir, "lesonpack.sha1")

    companion object {
        const val LESONPACK_ZIP_URL = "https://leson-os.online/pack/lesonpack.zip"
        const val LESONPACK_MCPACK_URL = "https://leson-os.online/pack/lesonpack.mcpack"
        const val LESONPACK_SHA1_URL = "https://leson-os.online/pack/lesonpack.sha1"

        // Deterministic UUIDs for LesonPack Bedrock manifest so updates replace cleanly
        val LESONPACK_HEADER_UUID: String =
            UUID.nameUUIDFromBytes("lesonos-lesonpack-bedrock-header-v2".toByteArray()).toString()
        val LESONPACK_MODULE_UUID: String =
            UUID.nameUUIDFromBytes("lesonos-lesonpack-bedrock-resources-v2".toByteArray()).toString()

        private val DIRECT_MOJANG_PATHS = listOf(
            "/storage/emulated/0/Android/data/com.mojang.minecraftpe/files/games/com.mojang",
            "/sdcard/Android/data/com.mojang.minecraftpe/files/games/com.mojang",
            "/storage/emulated/0/games/com.mojang"
        )
    }

    suspend fun checkLesonPackStatus(): LesonPackStatus = withContext(Dispatchers.IO) {
        val localSha = if (lesonPackShaFile.exists()) lesonPackShaFile.readText().trim() else ""
        val localExists = lesonPackMcpackFile.exists() && lesonPackMcpackFile.length() > 1024L
        var remoteSha = ""
        var remoteSize = 0L

        runCatching {
            val shaReq = Request.Builder().url(LESONPACK_SHA1_URL).build()
            httpClient.newCall(shaReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    remoteSha = resp.body?.string().orEmpty().trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                }
            }
        }
        runCatching {
            val headReq = Request.Builder().url(LESONPACK_ZIP_URL).head().build()
            httpClient.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    remoteSize = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                }
            }
        }

        val upToDate = localExists && (remoteSha.isBlank() || localSha.equals(remoteSha, ignoreCase = true))
        LesonPackStatus(
            downloaded = localExists,
            upToDate = upToDate,
            localSha1 = localSha,
            remoteSha1 = remoteSha,
            sizeBytes = if (localExists) lesonPackMcpackFile.length() else remoteSize,
            localFilePath = if (localExists) lesonPackMcpackFile.absolutePath else ""
        )
    }

    /**
     * Downloads LesonPack from leson-os.online (tries native .mcpack first, then converts /pack/lesonpack.zip
     * into a valid Bedrock .mcpack with PBR capability & manifest.json).
     */
    suspend fun downloadAndBuildLesonPack(
        onProgress: (SyncProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        onProgress(SyncProgress(true, "lesonpack", "Проверка актуального LesonPack на leson-os.online...", 8))
        val status = checkLesonPackStatus()

        // Clean stale local LesonPack artifacts before fetching fresh build
        packsDir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.startsWith("LesonPack", ignoreCase = true) || f.name == "lesonpack_src.zip")) {
                runCatching { f.delete() }
            }
        }

        // Try direct native .mcpack if server hosts one in future
        val directMcpackOk = runCatching {
            val req = Request.Builder().url(LESONPACK_MCPACK_URL).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val tmp = File(packsDir, "LesonPack.mcpack.part")
                resp.body?.byteStream()?.use { input ->
                    FileOutputStream(tmp).use { out -> input.copyTo(out) }
                } ?: return@use false
                if (lesonPackMcpackFile.exists()) lesonPackMcpackFile.delete()
                tmp.renameTo(lesonPackMcpackFile)
                true
            }
        }.getOrDefault(false)

        if (directMcpackOk) {
            if (status.remoteSha1.isNotBlank()) lesonPackShaFile.writeText(status.remoteSha1)
            onProgress(SyncProgress(false, "ready", "LesonPack.mcpack загружен!", 100))
            LauncherLogger.success("LesonPack", "Загружен нативный LesonPack.mcpack")
            return@withContext lesonPackMcpackFile
        }

        // Download official /pack/lesonpack.zip and build Bedrock LesonPack.mcpack
        val rawZip = File(packsDir, "lesonpack_src.zip")
        onProgress(SyncProgress(true, "lesonpack", "Загрузка LesonPack с leson-os.online...", 18))
        val req = Request.Builder().url(LESONPACK_ZIP_URL).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Сервер вернул HTTP ${resp.code} для LesonPack")
            val body = resp.body ?: throw IllegalStateException("Пустой ответ LesonPack")
            val total = body.contentLength()
            var loaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(rawZip).use { out ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                        loaded += r
                        val pct = if (total > 0) (18 + (loaded * 52 / total)).toInt().coerceIn(18, 70) else 45
                        onProgress(
                            SyncProgress(
                                true,
                                "lesonpack",
                                String.format("Загрузка LesonPack: %.2f МБ...", loaded / (1024f * 1024f)),
                                pct
                            )
                        )
                    }
                }
            }
        }

        val computedSha1 = sha1Of(rawZip)
        if (status.remoteSha1.isNotBlank() && !computedSha1.equals(status.remoteSha1, ignoreCase = true)) {
            LauncherLogger.warn("LesonPack", "SHA-1 отличается (локальный ${computedSha1.take(8)}, сервер ${status.remoteSha1.take(8)})")
        }

        onProgress(SyncProgress(true, "convert", "Сборка Bedrock пакета LesonPack.mcpack (PBR)...", 78))
        convertJavaZipToBedrockMcpack(rawZip, lesonPackMcpackFile, computedSha1)
        rawZip.delete()
        lesonPackShaFile.writeText(status.remoteSha1.ifBlank { computedSha1 })

        onProgress(SyncProgress(false, "ready", "LesonPack.mcpack готов к установке!", 100))
        LauncherLogger.success(
            "LesonPack",
            "Собран LesonPack.mcpack (${lesonPackMcpackFile.length() / 1024} КБ, SHA-1: ${computedSha1.take(8)})"
        )
        lesonPackMcpackFile
    }

    private fun convertJavaZipToBedrockMcpack(srcZip: File, destMcpack: File, sha1: String) {
        val tmp = File(destMcpack.parentFile, "${destMcpack.name}.tmp")
        val itemTextures = JSONObject()
        val addedEntries = mutableSetOf<String>()
        val shortSha = sha1.take(8).ifBlank { (System.currentTimeMillis() % 1_000_000L).toString() }
        val headerUuid = UUID.nameUUIDFromBytes("lesonos-lesonpack-bedrock-header-$shortSha".toByteArray()).toString()
        val moduleUuid = UUID.nameUUIDFromBytes("lesonos-lesonpack-bedrock-mod-$shortSha".toByteArray()).toString()
        val minorVer = ((System.currentTimeMillis() / 86_400_000L) % 1000).toInt().coerceAtLeast(1)
        val patchVer = ((shortSha.take(4).toIntOrNull(16) ?: 1) % 30000).coerceAtLeast(1)

        ZipFile(srcZip).use { zin ->
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zout ->
                fun putBytes(path: String, data: ByteArray) {
                    if (!addedEntries.add(path)) return
                    zout.putNextEntry(ZipEntry(path))
                    zout.write(data)
                    zout.closeEntry()
                }

                // 1. Bedrock manifest.json with unique per-update UUID + PBR support so Bedrock never flags duplicates
                val manifest = JSONObject().apply {
                    put("format_version", 2)
                    put("header", JSONObject().apply {
                        put("name", "§6LesonPack §7($shortSha)")
                        put("description", "Официальный ресурспак LesonOS-MC для Bedrock • $shortSha")
                        put("uuid", headerUuid)
                        put("version", JSONArray().put(2).put(minorVer).put(patchVer))
                        put("min_engine_version", JSONArray().put(1).put(21).put(0))
                    })
                    put("modules", JSONArray().put(JSONObject().apply {
                        put("description", "Текстуры и 3D-элементы LesonOS-MC")
                        put("type", "resources")
                        put("uuid", moduleUuid)
                        put("version", JSONArray().put(2).put(minorVer).put(patchVer))
                    }))
                    put("capabilities", JSONArray().put("pbr"))
                }
                putBytes("manifest.json", manifest.toString(2).toByteArray(Charsets.UTF_8))

                // 2. Map Java resourcepack entries to Bedrock layout
                val entries = zin.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val name = e.name.trimStart('/')
                    val data = zin.getInputStream(e).use { it.readBytes() }

                    when {
                        name.equals("pack.png", ignoreCase = true) -> {
                            putBytes("pack_icon.png", data)
                        }
                        name.startsWith("assets/minecraft/textures/") -> {
                            val rel = name.removePrefix("assets/minecraft/")
                            putBytes(rel, data)
                        }
                        name.startsWith("assets/leson/textures/") -> {
                            val rel = "textures/leson/" + name.removePrefix("assets/leson/textures/")
                            putBytes(rel, data)
                            if (rel.endsWith(".png") && !rel.endsWith("_n.png") && !rel.endsWith("_s.png")) {
                                val texKey = "leson_" + rel.substringAfterLast('/').removeSuffix(".png")
                                itemTextures.put(
                                    texKey,
                                    JSONObject().put("textures", rel.removeSuffix(".png"))
                                )
                            }
                        }
                        name.startsWith("assets/minecraft/sounds/") -> {
                            putBytes("sounds/" + name.removePrefix("assets/minecraft/sounds/"), data)
                        }
                        name.startsWith("assets/leson/sounds/") -> {
                            putBytes("sounds/leson/" + name.removePrefix("assets/leson/sounds/"), data)
                        }
                    }
                }

                // 3. Bedrock textures/item_texture.json registry
                if (itemTextures.length() > 0) {
                    val reg = JSONObject().apply {
                        put("resource_pack_name", "lesonpack")
                        put("texture_name", "atlas.items")
                        put("texture_data", itemTextures)
                    }
                    putBytes("textures/item_texture.json", reg.toString(2).toByteArray(Charsets.UTF_8))
                }
            }
        }

        if (destMcpack.exists()) destMcpack.delete()
        tmp.renameTo(destMcpack)
    }

    /**
     * Imports user-selected .mcpack / .mcaddon / .zip resource pack or shader pack
     * into launcher's pack library and inspects its Bedrock manifest.json.
     */
    suspend fun importPackFromUri(uri: Uri): BedrockPackItem? = withContext(Dispatchers.IO) {
        val rawName = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        } ?: "pack_${System.currentTimeMillis()}.mcpack"

        val safeName = rawName.replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        val finalName = if (safeName.endsWith(".mcpack", true) || safeName.endsWith(".mcaddon", true)) {
            safeName
        } else {
            safeName.substringBeforeLast('.') + ".mcpack"
        }

        val dest = File(packsDir, finalName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out) }
        } ?: return@withContext null

        val inspected = inspectPackFile(dest)
        LauncherLogger.success(
            "Packs",
            "Добавлен ${if (inspected.isShader) "шейдер" else "ресурспак"}: ${inspected.name} (${dest.name})"
        )
        inspected
    }

    fun scanLibraryPacks(existingOrder: List<BedrockPackItem>): List<BedrockPackItem> {
        val freshByPath = mutableMapOf<String, BedrockPackItem>()
        val files = packsDir.listFiles()
            ?.filter {
                it.isFile && (it.name.endsWith(".mcpack", true) || it.name.endsWith(".mcaddon", true))
            }
            ?.sortedBy { if (it.name.equals("LesonPack.mcpack", true)) "" else it.name.lowercase() }
            ?: emptyList()

        for (f in files) {
            freshByPath[f.absolutePath] = inspectPackFile(f)
        }

        val result = mutableListOf<BedrockPackItem>()
        val seenPaths = mutableSetOf<String>()
        // Keep existing order & enabled toggle, while refreshing changed metadata/UUID (e.g. updated LesonPack)
        for (old in existingOrder) {
            val fresh = freshByPath[old.filePath]
            if (fresh != null && seenPaths.add(old.filePath)) {
                result += fresh.copy(enabled = old.enabled)
            }
        }
        // Add newly discovered files
        for (f in files) {
            if (seenPaths.add(f.absolutePath)) {
                freshByPath[f.absolutePath]?.let { result += it }
            }
        }
        return result
    }

    fun inspectPackFile(file: File): BedrockPackItem {
        var name = file.nameWithoutExtension
        var desc = ""
        var uuid = UUID.nameUUIDFromBytes(file.name.toByteArray()).toString()
        var version = listOf(1, 0, 0)
        var isShader = file.name.contains("shader", true) ||
            file.name.contains("pbr", true) ||
            file.name.contains("rtx", true) ||
            file.name.contains("vibrant", true) ||
            file.name.contains("deferred", true)

        runCatching {
            ZipFile(file).use { zip ->
                val manifestEntry = zip.entries().toList().firstOrNull {
                    !it.isDirectory && it.name.endsWith("manifest.json", ignoreCase = true)
                }
                if (manifestEntry != null) {
                    val raw = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
                    val obj = JSONObject(raw)
                    val header = obj.optJSONObject("header")
                    if (header != null) {
                        name = header.optString("name", name).replace(Regex("§."), "").ifBlank { name }
                        desc = header.optString("description", "").replace(Regex("§."), "")
                        uuid = header.optString("uuid", uuid).ifBlank { uuid }
                        val verArr = header.optJSONArray("version")
                        if (verArr != null && verArr.length() >= 3) {
                            version = listOf(verArr.optInt(0, 1), verArr.optInt(1, 0), verArr.optInt(2, 0))
                        }
                    }
                    val caps = obj.optJSONArray("capabilities")
                    if (caps != null) {
                        for (i in 0 until caps.length()) {
                            val cap = caps.optString(i).lowercase()
                            if (cap == "pbr" || cap == "raytraced") isShader = true
                        }
                    }
                }
                // Check for RenderDragon / Deferred lighting / PBR folder inside archive
                val hasRendererFiles = zip.entries().toList().any {
                    it.name.contains("renderer/materials", true) ||
                        it.name.contains("lighting/global.json", true) ||
                        it.name.contains("atmospherics/", true)
                }
                if (hasRendererFiles) isShader = true
            }
        }

        val isLeson = file.name.equals("LesonPack.mcpack", true) ||
            uuid == LESONPACK_HEADER_UUID ||
            name.contains("LesonPack", ignoreCase = true)
        return BedrockPackItem(
            id = uuid,
            name = name,
            description = desc,
            filePath = file.absolutePath,
            fileName = file.name,
            version = version,
            isShader = isShader && !isLeson,
            isLesonPack = isLeson,
            enabled = true,
            sizeBytes = file.length()
        )
    }

    fun deletePack(pack: BedrockPackItem): Boolean {
        val f = File(pack.filePath)
        val ok = f.delete()
        if (pack.isLesonPack) lesonPackShaFile.delete()
        if (ok) LauncherLogger.info("Packs", "Удалён пакет: ${pack.name}")
        return ok
    }

    fun clearLesonPackCache(): Boolean {
        var deletedAny = false
        packsDir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.startsWith("LesonPack", ignoreCase = true) || f.name == "lesonpack.sha1" || f.name == "lesonpack_src.zip")) {
                if (f.delete()) deletedAny = true
            }
        }
        findDirectMojangDir()?.let { dir ->
            File(dir, "resource_packs").listFiles()?.forEach { sub ->
                if (sub.isDirectory && sub.name.startsWith("leson_")) {
                    if (sub.deleteRecursively()) deletedAny = true
                }
            }
        }
        LauncherLogger.info("LesonPack", "Локальный кэш LesonPack очищен.")
        return deletedAny
    }

    /**
     * Universal Android 8-16 method: sends .mcpack directly to Minecraft Bedrock (com.mojang.minecraftpe)
     * so Bedrock natively imports and registers the resource pack / shader.
     */
    fun sendMcpackToBedrock(file: File): Boolean {
        if (!file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/octet-stream")
                setPackage(BedrockManager.PKG_BEDROCK)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
            } else {
                // Fallback chooser without explicit package restriction
                val generic = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/octet-stream")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(generic)
            }
            LauncherLogger.success("Packs", "Передан ${file.name} в Minecraft Bedrock для импорта!")
            true
        }.getOrElse {
            LauncherLogger.error("Packs", "Не удалось передать ${file.name} в Bedrock: ${it.message}")
            false
        }
    }

    // === DIRECT PRE-GAME CONFIG IN games/com.mojang (options.txt + global_resource_packs.json) ===

    fun findDirectMojangDir(): File? {
        for (p in DIRECT_MOJANG_PATHS) {
            val f = File(p)
            if (canActuallyWriteMojangDir(f)) return f
        }
        val ext = Environment.getExternalStorageDirectory()
        val candidate = File(ext, "Android/data/com.mojang.minecraftpe/files/games/com.mojang")
        if (canActuallyWriteMojangDir(candidate)) return candidate
        return null
    }

    /**
     * Real write-probe check: on Android 11+ Scoped Storage, File.canWrite() may falsely return true
     * on /storage/emulated/0/games/com.mojang even though open() throws EPERM.
     */
    private fun canActuallyWriteMojangDir(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        return runCatching {
            val mcpe = File(dir, "minecraftpe")
            if (!mcpe.exists() && !mcpe.mkdirs()) return@runCatching false
            val probe = File(mcpe, ".lesonos_write_probe")
            probe.writeText("ok")
            probe.delete()
            true
        }.getOrDefault(false)
    }

    fun hasMojangFolderAccess(treeUriStr: String): Boolean {
        if (findDirectMojangDir() != null) return true
        if (treeUriStr.isBlank()) return false
        return runCatching {
            val doc = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr))
            doc != null && doc.exists() && doc.canWrite()
        }.getOrDefault(false)
    }

    /**
     * Applies pre-game Bedrock graphics & shaders settings to minecraftpe/options.txt
     * AND deploys enabled packs to resource_packs/ + minecraftpe/global_resource_packs.json.
     * IMPORTANT: Does NOT touch `mp_username` (player nickname stays strictly controlled by Bedrock/Xbox).
     */
    suspend fun applyPreGameConfigToMojang(
        treeUriStr: String,
        graphics: BedrockGraphicsConfig,
        packs: List<BedrockPackItem>
    ): ApplyResult = withContext(Dispatchers.IO) {
        val enabledPacks = packs.filter { it.enabled && File(it.filePath).exists() }

        // 1. Direct File access (Waydroid, Android <=10, or unlocked storage)
        val directDir = findDirectMojangDir()
        if (directDir != null) {
            val res = runCatching { applyViaDirectFile(directDir, graphics, enabledPacks) }
            if (res.isSuccess) return@withContext res.getOrThrow()
            LauncherLogger.warn("BedrockCfg", "Прямая запись заблокирована Android (EPERM): ${res.exceptionOrNull()?.message}")
        }

        // 2. SAF DocumentTree access (user-linked games/com.mojang folder)
        if (treeUriStr.isNotBlank()) {
            val safRes = runCatching {
                val tree = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr))
                if (tree != null && tree.exists() && tree.canWrite()) {
                    applyViaSafTree(tree, graphics, enabledPacks)
                } else null
            }
            val value = safRes.getOrNull()
            if (value != null) return@withContext value
            if (safRes.isFailure) {
                LauncherLogger.warn("BedrockCfg", "SAF запись не удалась: ${safRes.exceptionOrNull()?.message}")
            }
        }

        ApplyResult(
            applied = false,
            message = "Android ограничивает прямую запись в games/com.mojang. Используйте кнопку «В Bedrock ↗» — импорт .mcpack работает без прав доступа!"
        )
    }

    private fun applyViaDirectFile(
        mojangDir: File,
        graphics: BedrockGraphicsConfig,
        enabledPacks: List<BedrockPackItem>
    ): ApplyResult {
        val mcpeDir = File(mojangDir, "minecraftpe").apply { mkdirs() }
        val rpDir = File(mojangDir, "resource_packs").apply { mkdirs() }

        // Patch options.txt preserving ALL existing keys (and NEVER altering mp_username!)
        val optionsFile = File(mcpeDir, "options.txt")
        val existingText = if (optionsFile.exists()) optionsFile.readText() else ""
        optionsFile.writeText(patchBedrockOptionsTxt(existingText, graphics))

        // Purge old launcher-managed leson_* folders first so stale LesonPack copies don't pile up
        rpDir.listFiles()?.forEach { sub ->
            if (sub.isDirectory && sub.name.startsWith("leson_")) {
                runCatching { sub.deleteRecursively() }
            }
        }

        // Extract enabled packs & write global_resource_packs.json
        val activeArr = JSONArray()
        for (pack in enabledPacks) {
            val folderName = "leson_${pack.id.take(8)}"
            val targetDir = File(rpDir, folderName)
            extractZipToDir(File(pack.filePath), targetDir)
            activeArr.put(JSONObject().apply {
                put("pack_id", pack.id)
                put("version", JSONArray().apply { pack.version.forEach { put(it) } })
            })
        }
        File(mcpeDir, "global_resource_packs.json").writeText(activeArr.toString(2))

        LauncherLogger.success(
            "BedrockCfg",
            "Применено в ${mojangDir.absolutePath}: графика/шейдеры (mode=${graphics.graphicsMode}) и ${enabledPacks.size} паков."
        )
        return ApplyResult(
            applied = true,
            message = "Настройки графики/шейдеров и ${enabledPacks.size} паков записаны в games/com.mojang до запуска!"
        )
    }

    private fun applyViaSafTree(
        mojangTree: DocumentFile,
        graphics: BedrockGraphicsConfig,
        enabledPacks: List<BedrockPackItem>
    ): ApplyResult {
        val mcpeDir = mojangTree.findFile("minecraftpe") ?: mojangTree.createDirectory("minecraftpe")
            ?: return ApplyResult(false, "Нет прав записи в minecraftpe/")

        val existingOpt = mcpeDir.findFile("options.txt")
        val existingText = if (existingOpt != null) {
            context.contentResolver.openInputStream(existingOpt.uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        } else ""

        val optDoc = existingOpt ?: mcpeDir.createFile("text/plain", "options.txt")
        if (optDoc != null) {
            context.contentResolver.openOutputStream(optDoc.uri, "wt")?.use { out ->
                out.write(patchBedrockOptionsTxt(existingText, graphics).toByteArray(Charsets.UTF_8))
            }
        }

        // Clean up stale leson_* pack folders via SAF if resource_packs is accessible
        runCatching {
            val keepNames = enabledPacks.map { "leson_${it.id.take(8)}" }.toSet()
            mojangTree.findFile("resource_packs")?.listFiles()?.forEach { entry ->
                val n = entry.name.orEmpty()
                if (entry.isDirectory && n.startsWith("leson_") && n !in keepNames) {
                    entry.delete()
                }
            }
        }

        // Write global_resource_packs.json for enabled packs
        val activeArr = JSONArray()
        for (pack in enabledPacks) {
            activeArr.put(JSONObject().apply {
                put("pack_id", pack.id)
                put("version", JSONArray().apply { pack.version.forEach { put(it) } })
            })
        }
        val grpDoc = mcpeDir.findFile("global_resource_packs.json")
            ?: mcpeDir.createFile("application/json", "global_resource_packs.json")
        if (grpDoc != null) {
            context.contentResolver.openOutputStream(grpDoc.uri, "wt")?.use { out ->
                out.write(activeArr.toString(2).toByteArray(Charsets.UTF_8))
            }
        }

        LauncherLogger.success("BedrockCfg", "Применено через SAF в games/com.mojang/minecraftpe/options.txt")
        return ApplyResult(
            applied = true,
            message = "Настройки графики/шейдеров применены в options.txt! Для новых .mcpack нажмите «В Bedrock»."
        )
    }

    private fun patchBedrockOptionsTxt(existing: String, g: BedrockGraphicsConfig): String {
        val updates = linkedMapOf(
            "graphics_mode" to g.graphicsMode.toString(),
            "gfx_viewdistance" to (g.viewDistanceChunks.coerceIn(6, 28) * 16).toString(),
            "gfx_max_framerate" to g.maxFps.toString(),
            "gfx_fancygraphics" to if (g.fancyGraphics) "1" else "0",
            "gfx_smoothlighting" to if (g.smoothLighting) "1" else "0",
            "gfx_fancyskies" to if (g.fancySkies) "1" else "0",
            "gfx_render_clouds" to if (g.renderClouds) "1" else "0",
            "gfx_transparentleaves" to if (g.fancyGraphics) "1" else "0",
            "gfx_msaa" to g.msaaLevel.toString(),
            "gfx_deferred_rendering" to if (g.graphicsMode == 2) "1" else "0",
            "gfx_enable_vibrant_visuals" to if (g.graphicsMode == 2) "1" else "0"
        )

        val seen = mutableSetOf<String>()
        val outLines = mutableListOf<String>()
        for (line in existing.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val sep = trimmed.indexOf(':')
            if (sep > 0) {
                val key = trimmed.substring(0, sep)
                val replacement = updates[key]
                if (replacement != null) {
                    outLines += "$key:$replacement"
                    seen += key
                } else {
                    // Preserve all other Bedrock settings untouched (including mp_username)
                    outLines += trimmed
                }
            } else {
                outLines += trimmed
            }
        }
        for ((k, v) in updates) {
            if (k !in seen) outLines += "$k:$v"
        }
        return outLines.joinToString("\n") + "\n"
    }

    private fun extractZipToDir(zipFile: File, targetDir: File) {
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()
        ZipFile(zipFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                val outFile = File(targetDir, e.name)
                if (!outFile.canonicalPath.startsWith(targetDir.canonicalPath)) continue
                if (e.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    zip.getInputStream(e).use { input ->
                        FileOutputStream(outFile).use { out -> input.copyTo(out) }
                    }
                }
            }
        }
    }

    private fun sha1Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buf = ByteArray(16384)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    data class ApplyResult(val applied: Boolean, val message: String)
}
