package com.lesonos.launcher.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.lesonos.launcher.data.model.Account
import com.lesonos.launcher.data.model.DistroModule
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.data.model.LauncherSettings
import com.lesonos.launcher.data.model.RendererBackend
import com.lesonos.launcher.data.model.SyncProgress
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class GameSyncEngine(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    val rootDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "lesonos_mc")

    val commonDir: File get() = File(rootDir, "common")
    val librariesDir: File get() = File(commonDir, "libraries")
    val versionsDir: File get() = File(commonDir, "versions")
    val assetsDir: File get() = File(commonDir, "assets")
    val runtimesDir: File get() = File(context.filesDir, "runtimes")

    fun instanceDir(serverId: String): File = File(File(rootDir, "instances"), serverId)
    fun modsDir(serverId: String): File = File(instanceDir(serverId), "mods")
    fun shaderPacksDir(serverId: String): File = File(instanceDir(serverId), "shaderpacks")

    fun listShaderPacks(serverId: String): List<File> {
        val dir = shaderPacksDir(serverId)
        if (!dir.exists()) dir.mkdirs()
        return dir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".zip", true) || it.isDirectory) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    suspend fun importShaderPack(serverId: String, uri: Uri): File? = withContext(Dispatchers.IO) {
        val dir = shaderPacksDir(serverId)
        if (!dir.exists()) dir.mkdirs()
        val displayName = resolveFileName(uri) ?: "shaderpack_${System.currentTimeMillis()}.zip"
        val cleanName = displayName.replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        val dest = File(dir, cleanName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: return@withContext null
        LauncherLogger.success("Shaders", "Импортирован шейдерпак Iris: ${dest.name}")
        dest
    }

    fun deleteShaderPack(file: File): Boolean {
        val ok = file.deleteRecursively()
        if (ok) LauncherLogger.info("Shaders", "Удалён шейдерпак: ${file.name}")
        return ok
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        File(commonDir, "versions").deleteRecursively()
        File(commonDir, "libraries").deleteRecursively()
        LauncherLogger.info("Cache", "Кэш версий и библиотек очищен.")
    }

    suspend fun syncServerProfile(
        server: DistroServer,
        account: Account,
        settings: LauncherSettings,
        onProgress: (SyncProgress) -> Unit
    ): SyncResult = withContext(Dispatchers.IO) {
        val instDir = instanceDir(server.id)
        val mDir = modsDir(server.id)
        val sDir = shaderPacksDir(server.id)
        val cfgDir = File(instDir, "config")
        listOf(instDir, mDir, sDir, cfgDir, librariesDir, versionsDir, assetsDir).forEach {
            if (!it.exists()) it.mkdirs()
        }

        onProgress(SyncProgress(true, "init", "Подготовка профиля ${server.name}...", 4))
        LauncherLogger.info("Sync", "Начата синхронизация ${server.id} (MC ${server.minecraftVersion} Fabric)")

        // Flatten all modules & subModules
        val allModules = mutableListOf<DistroModule>()
        fun collect(list: List<DistroModule>) {
            for (m in list) {
                allModules += m
                if (m.subModules.isNotEmpty()) collect(m.subModules)
            }
        }
        collect(server.modules)

        val total = allModules.size.coerceAtLeast(1)
        var verified = 0
        var downloaded = 0
        val expectedModFiles = mutableSetOf<String>()

        for ((idx, module) in allModules.withIndex()) {
            val pct = 8 + ((idx + 1) * 72 / total)
            val label = module.name.ifBlank { module.id }
            val url = module.artifact.url
            if (url.isBlank()) continue

            val targetFile = resolveModuleFile(module, server.id)
            if (module.type.equals("FabricMod", ignoreCase = true) ||
                module.type.equals("ForgeMod", ignoreCase = true)
            ) {
                expectedModFiles += targetFile.name
            }

            val needsDownload = !isFileValid(targetFile, module.artifact.size, module.artifact.md5)
            if (needsDownload) {
                onProgress(SyncProgress(true, "download", "Загрузка $label...", pct))
                targetFile.parentFile?.mkdirs()
                downloadFile(url, targetFile)
                downloaded++
                LauncherLogger.info("Download", "Загружен: ${targetFile.name}")
            } else {
                verified++
                onProgress(SyncProgress(true, "verify", "Проверка $label...", pct))
            }
        }

        // Remove stale mods not present in distribution.json
        if (expectedModFiles.isNotEmpty()) {
            mDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".jar") && file.name !in expectedModFiles) {
                    file.delete()
                    LauncherLogger.info("Sync", "Удалён устаревший мод: ${file.name}")
                }
            }
        }

        // Fetch Mojang version manifest for MC 26.3 metadata (non-fatal if offline)
        onProgress(SyncProgress(true, "manifest", "Проверка метаданных MC ${server.minecraftVersion}...", 84))
        syncMojangVersionJson(server.minecraftVersion)

        // Write servers.dat with acceptTextures = 1
        if (settings.autoAcceptResourcePack) {
            onProgress(SyncProgress(true, "servers", "Настройка автопринятия ресурспаков (servers.dat)...", 89))
            ServersDatWriter.writeTo(instDir)
            LauncherLogger.success("Sync", "Записан servers.dat (acceptTextures=1) для leson-os.online и eu.leson-os.online")
        }

        // Write mobile-tuned options.txt (only if missing so user tweaks persist)
        val optionsFile = File(instDir, "options.txt")
        if (!optionsFile.exists()) {
            optionsFile.writeText(
                """
                lang:ru_ru
                renderDistance:8
                simulationDistance:6
                enableVsync:false
                entityShadows:false
                particles:1
                maxFps:120
                autoJump:true
                touchscreen:true
                """.trimIndent() + "\n"
            )
        }

        // Write Iris shader properties
        val irisProps = File(cfgDir, "iris.properties")
        val shaderPackName = if (settings.irisShadersEnabled) settings.selectedShaderPack else ""
        irisProps.writeText(
            """
            # LesonOS Launcher Mobile - Iris Shaders config
            enableShaders=${settings.irisShadersEnabled && shaderPackName.isNotBlank()}
            shaderPack=$shaderPackName
            """.trimIndent() + "\n"
        )

        // Write Pojav / Zalith / Embedded compatible launch profile JSON
        onProgress(SyncProgress(true, "profile", "Генерация профиля запуска MC 26.3 Fabric...", 95))
        val launchManifest = writeLaunchManifest(instDir, server, account, settings)

        onProgress(SyncProgress(false, "ready", "Профиль MC ${server.minecraftVersion} готов!", 100))
        LauncherLogger.success(
            "Sync",
            "Синхронизация завершена: проверено $verified, загружено $downloaded модулей. Модов: ${expectedModFiles.size}."
        )

        SyncResult(
            instanceDir = instDir,
            launchManifestFile = launchManifest,
            modsCount = expectedModFiles.size,
            downloadedCount = downloaded,
            verifiedCount = verified
        )
    }

    private fun writeLaunchManifest(
        instDir: File,
        server: DistroServer,
        account: Account,
        settings: LauncherSettings
    ): File {
        val renderer = RendererBackend.fromId(settings.rendererId)
        val manifest = JSONObject().apply {
            put("launcher", "LesonOS-Launcher-Mobile")
            put("serverId", server.id)
            put("serverName", server.name)
            put("serverAddress", server.address)
            put("minecraftVersion", server.minecraftVersion)
            put("fabricLoader", "0.19.5")
            put("javaMajorRequired", server.javaOptions.suggestedMajor)
            put("gameDir", instDir.absolutePath)
            put("commonDir", commonDir.absolutePath)
            put("ramMinMb", settings.ramMinMb)
            put("ramMaxMb", settings.ramMaxMb)
            put("renderer", renderer.id)
            put("rendererLibrary", renderer.envLibrary)
            put("renderScalePercent", settings.renderScalePercent)
            put("autoConnect", settings.autoConnect)
            put("quickPlayMultiplayer", "${server.address}:25565")
            put("autoAcceptResourcePack", settings.autoAcceptResourcePack)
            put("irisShadersEnabled", settings.irisShadersEnabled)
            put("selectedShaderPack", settings.selectedShaderPack)
            put("jvmArgs", settings.jvmExtraArgs)
            put("account", JSONObject().apply {
                put("username", account.displayName)
                put("uuid", account.uuid)
                put("type", account.type.name.lowercase())
                put("rank", account.rank)
            })
            put("touchControls", JSONObject().apply {
                put("enabled", settings.touchControlsEnabled)
                put("layout", settings.touchLayoutId)
                put("opacity", settings.touchOpacity.toDouble())
                put("scale", settings.touchScale.toDouble())
                put("sensitivity", settings.touchSensitivity.toDouble())
            })
        }
        val file = File(instDir, "lesonos_launch_profile.json")
        file.writeText(manifest.toString(2))

        // Standard launcher_profiles.json for interoperability with Pojav/Zalith/Mojo cores
        val profiles = JSONObject().apply {
            put("selectedProfile", server.id)
            put("profiles", JSONObject().apply {
                put(server.id, JSONObject().apply {
                    put("name", server.name)
                    put("lastVersionId", "${server.minecraftVersion}-fabric-0.19.5")
                    put("gameDir", instDir.absolutePath)
                    put("javaArgs", "-Xms${settings.ramMinMb}M -Xmx${settings.ramMaxMb}M ${settings.jvmExtraArgs}")
                    put("serverAddress", server.address)
                })
            })
            put("authenticationDatabase", JSONObject().apply {
                put(account.uuid, JSONObject().apply {
                    put("username", account.username)
                    put("displayName", account.displayName)
                    put("uuid", account.uuid)
                    put("accessToken", account.accessToken)
                })
            })
            put("lesonosServers", JSONArray().apply {
                put("leson-os.online")
                put("eu.leson-os.online")
            })
        }
        File(instDir, "launcher_profiles.json").writeText(profiles.toString(2))
        return file
    }

    private fun syncMojangVersionJson(mcVersion: String) {
        val verDir = File(versionsDir, mcVersion)
        val verJson = File(verDir, "$mcVersion.json")
        if (verJson.exists() && verJson.length() > 100) return
        runCatching {
            val req = Request.Builder()
                .url("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                val root = JSONObject(resp.body?.string().orEmpty())
                val versions = root.optJSONArray("versions") ?: return
                for (i in 0 until versions.length()) {
                    val v = versions.optJSONObject(i) ?: continue
                    if (v.optString("id") == mcVersion) {
                        val url = v.optString("url")
                        if (url.isNotBlank()) {
                            verDir.mkdirs()
                            downloadFile(url, verJson)
                            LauncherLogger.info("Mojang", "Загружен манифест Minecraft $mcVersion")
                        }
                        break
                    }
                }
            }
        }
    }

    private fun resolveModuleFile(module: DistroModule, serverId: String): File {
        val urlName = module.artifact.url.substringAfterLast('/').substringBefore('?')
            .replace("%2B", "+")
            .replace("%20", " ")
        return when (module.type) {
            "FabricMod", "ForgeMod" -> {
                val fileName = urlName.ifBlank { "${module.id.replace(':', '_')}.jar" }
                File(modsDir(serverId), fileName)
            }
            "VersionManifest" -> {
                val id = module.id.ifBlank { "26.3-fabric-0.19.5" }
                File(File(versionsDir, id), "$id.json")
            }
            else -> {
                val parts = module.id.split(":")
                if (parts.size >= 3) {
                    val groupPath = parts[0].replace('.', File.separatorChar)
                    val artifact = parts[1]
                    val ver = parts[2]
                    File(librariesDir, "$groupPath/$artifact/$ver/$artifact-$ver.jar")
                } else {
                    File(librariesDir, urlName.ifBlank { "${module.id}.jar" })
                }
            }
        }
    }

    private fun isFileValid(file: File, expectedSize: Long, expectedMd5: String): Boolean {
        if (!file.exists() || !file.isFile) return false
        if (expectedSize > 0 && file.length() != expectedSize) return false
        if (expectedMd5.isNotBlank() && expectedMd5 != "0") {
            return md5Of(file).equals(expectedMd5, ignoreCase = true)
        }
        return file.length() > 0
    }

    private fun md5Of(file: File): String {
        val md = MessageDigest.getInstance("MD5")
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

    private fun downloadFile(url: String, dest: File) {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Ошибка загрузки $url (HTTP ${resp.code})")
            }
            val tmp = File(dest.parentFile, "${dest.name}.part")
            resp.body?.byteStream()?.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Пустой ответ от $url")
            if (dest.exists()) dest.delete()
            tmp.renameTo(dest)
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return uri.lastPathSegment
    }

    data class SyncResult(
        val instanceDir: File,
        val launchManifestFile: File,
        val modsCount: Int,
        val downloadedCount: Int,
        val verifiedCount: Int
    )
}
