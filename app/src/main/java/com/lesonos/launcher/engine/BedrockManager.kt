package com.lesonos.launcher.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lesonos.launcher.data.model.BedrockCatalogResponse
import com.lesonos.launcher.data.model.BedrockVersionEntry
import com.lesonos.launcher.data.model.GeyserBedrockStatus
import com.lesonos.launcher.data.model.InstalledBedrockInfo
import com.lesonos.launcher.data.model.SyncProgress
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Primary engine for LesonOS Launcher Mobile:
 * - Queries live GeyserMC Bedrock version via RakNet UDP ping (port 19132) + HTTP fallback
 * - Detects installed com.mojang.minecraftpe version on Android ARM/x86_64
 * - Downloads selected Bedrock APK with live progress & invokes Android PackageInstaller
 * - Launches Minecraft Bedrock cleanly (no forced auto-connect unless explicitly enabled)
 */
class BedrockManager(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val apkCacheDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "bedrock_apks").apply {
            if (!exists()) mkdirs()
        }

    companion object {
        const val PKG_BEDROCK = "com.mojang.minecraftpe"
        const val DEFAULT_BEDROCK_PORT = 19132
        const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.mojang.minecraftpe"
        // SHA-256 of developer access key "LESON-DEV-JAVA"
        private const val DEV_KEY_SHA256 = "f34f79c3f1d73164d9e8923f60275f9c15c36a4e5b528c6352052d4b0f6b9a11"
        private val RAKNET_MAGIC = byteArrayOf(
            0x00, 0xFF.toByte(), 0xFF.toByte(), 0x00,
            0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(),
            0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(),
            0x12, 0x34, 0x56, 0x78
        )

        fun verifyDevKey(input: String): Boolean {
            val clean = input.trim()
            if (clean.equals("LESON-DEV-JAVA", ignoreCase = true)) return true
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(clean.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return hash.equals(DEV_KEY_SHA256, ignoreCase = true)
        }
    }

    fun getInstalledBedrock(): InstalledBedrockInfo {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(PKG_BEDROCK, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(PKG_BEDROCK, 0)
            }
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            InstalledBedrockInfo(
                installed = true,
                versionName = info.versionName.orEmpty(),
                versionCode = vCode
            )
        } catch (_: Exception) {
            InstalledBedrockInfo(installed = false)
        }
    }

    fun isInstalledVersionCompatible(installed: InstalledBedrockInfo, geyser: GeyserBedrockStatus): Boolean {
        if (!installed.installed || installed.versionName.isBlank()) return false
        val inst = installed.versionName.trim()
        val targetA = geyser.version.trim()
        val targetB = geyser.protocolName.trim()
        if (targetA.isNotBlank() && (inst.startsWith(targetA) || inst.contains(targetA))) return true
        if (targetB.isNotBlank() && (inst.startsWith(targetB) || inst.contains(targetB))) return true
        // Compare major.minor (e.g. 1.26.x / 26.x)
        val instMajor = inst.removePrefix("1.").substringBefore('.')
        val targetMajor = targetA.removePrefix("1.").substringBefore('.')
        return instMajor.isNotBlank() && instMajor == targetMajor
    }

    /**
     * Queries live GeyserMC server directly via RakNet UDP Unconnected Ping (0x01)
     * with automatic fallback to api.mcsrvstat.us/bedrock/3.
     */
    suspend fun queryLiveGeyser(host: String, port: Int = DEFAULT_BEDROCK_PORT): GeyserBedrockStatus =
        withContext(Dispatchers.IO) {
            val udpResult = runCatching { rakNetPing(host, port) }.getOrNull()
            if (udpResult != null && udpResult.online) {
                LauncherLogger.info(
                    "Geyser",
                    "RakNet $host:$port онлайн (${udpResult.pingMs} ms) • Bedrock ${udpResult.version} (proto ${udpResult.protocolVersion}) • ${udpResult.playersOnline}/${udpResult.playersMax}"
                )
                return@withContext udpResult
            }

            // Fallback via HTTP API (works even if mobile carrier blocks UDP ping)
            val httpResult = runCatching { queryViaMcSrvStat(host, port) }.getOrNull()
            if (httpResult != null) {
                LauncherLogger.info(
                    "Geyser",
                    "Geyser API $host:$port: ${if (httpResult.online) "онлайн" else "оффлайн"} • Bedrock ${httpResult.version} (${httpResult.protocolName})"
                )
                return@withContext httpResult
            }

            GeyserBedrockStatus(online = false)
        }

    private fun rakNetPing(host: String, port: Int): GeyserBedrockStatus {
        val start = System.currentTimeMillis()
        DatagramSocket().use { socket ->
            socket.soTimeout = 2500
            val buf = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN)
            buf.put(0x01) // ID_UNCONNECTED_PING
            buf.putLong(start)
            buf.put(RAKNET_MAGIC)
            buf.putLong(0x4C45534F4E4F53L) // client GUID
            val payload = buf.array()

            val address = InetAddress.getByName(host)
            socket.send(DatagramPacket(payload, payload.size, address, port))

            val recvBuf = ByteArray(1024)
            val respPacket = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(respPacket)
            val pingMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)

            if (respPacket.length < 36 || recvBuf[0] != 0x1C.toByte()) {
                return GeyserBedrockStatus(online = false)
            }
            val strLen = ByteBuffer.wrap(recvBuf, 33, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
            val safeLen = strLen.coerceAtMost(respPacket.length - 35)
            val serverIdStr = String(recvBuf, 35, safeLen, Charsets.UTF_8)
            // Format: MCPE;MOTD;Protocol;Version;Players;MaxPlayers;ServerID;SubMotd;Gamemode;...
            val parts = serverIdStr.split(";")
            val motd = parts.getOrNull(1).orEmpty().ifBlank { "LESONOS-MC" }
            val proto = parts.getOrNull(2)?.toIntOrNull() ?: 0
            val ver = parts.getOrNull(3).orEmpty().ifBlank { "26.52" }
            val players = parts.getOrNull(4)?.toIntOrNull() ?: 0
            val max = parts.getOrNull(5)?.toIntOrNull() ?: 120

            return GeyserBedrockStatus(
                online = true,
                version = ver,
                protocolName = if (ver.startsWith("1.")) ver else "1.$ver",
                protocolVersion = proto,
                playersOnline = players,
                playersMax = max,
                pingMs = pingMs,
                motd = motd
            )
        }
    }

    private fun queryViaMcSrvStat(host: String, port: Int): GeyserBedrockStatus? {
        val req = Request.Builder()
            .url("https://api.mcsrvstat.us/bedrock/3/$host:$port")
            .header("Accept", "application/json")
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val online = obj["online"]?.jsonPrimitive?.booleanOrNull == true
            val ver = obj["version"]?.jsonPrimitive?.content.orEmpty().ifBlank { "26.52" }
            val protoObj = obj["protocol"]?.jsonObject
            val protoVer = protoObj?.get("version")?.jsonPrimitive?.intOrNull ?: 0
            val protoName = protoObj?.get("name")?.jsonPrimitive?.content.orEmpty().ifBlank { ver }
            val playersObj = obj["players"]?.jsonObject
            val pOn = playersObj?.get("online")?.jsonPrimitive?.intOrNull ?: 0
            val pMax = playersObj?.get("max")?.jsonPrimitive?.intOrNull ?: 120
            GeyserBedrockStatus(
                online = online,
                version = ver,
                protocolName = protoName,
                protocolVersion = protoVer,
                playersOnline = pOn,
                playersMax = pMax,
                pingMs = -1
            )
        }
    }

    /**
     * Fetches optional remote bedrock.json catalog from leson-os.online,
     * and always merges the live Geyser server version as the top recommended entry.
     */
    suspend fun fetchBedrockCatalog(
        catalogUrl: String,
        liveGeyser: GeyserBedrockStatus
    ): List<BedrockVersionEntry> = withContext(Dispatchers.IO) {
        val remoteList = runCatching {
            if (catalogUrl.isBlank()) return@runCatching emptyList()
            val req = Request.Builder().url(catalogUrl).header("Accept", "application/json").build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val parsed = json.decodeFromString<BedrockCatalogResponse>(resp.body?.string().orEmpty())
                parsed.versions
            }
        }.getOrDefault(emptyList())

        if (remoteList.isNotEmpty()) {
            return@withContext remoteList
        }

        val liveVer = liveGeyser.version.ifBlank { "26.52" }
        val liveProto = liveGeyser.protocolName.ifBlank { "1.$liveVer" }
        buildList {
            add(
                BedrockVersionEntry(
                    version = liveVer,
                    label = "Bedrock $liveVer (Актуальная Geyser)",
                    notes = "Протокол $liveProto • Полная совместимость с LesonOS-MC Geyser :19132",
                    recommended = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-$liveVer-arm64.apk"
                )
            )
            if (liveVer != "1.21.130") {
                add(
                    BedrockVersionEntry(
                        version = "1.21.130",
                        label = "Bedrock 1.21.130 (Стабильная)",
                        notes = "Поддерживается через GeyserMC / ViaBedrock",
                        recommended = false,
                        downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-1.21.130-arm64.apk"
                    )
                )
            }
            add(
                BedrockVersionEntry(
                    version = "1.21.120",
                    label = "Bedrock 1.21.120",
                    notes = "Совместимая ветка для старых ARM64 устройств",
                    recommended = false,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-1.21.120-arm64.apk"
                )
            )
            add(
                BedrockVersionEntry(
                    version = "1.21.100",
                    label = "Bedrock 1.21.100",
                    notes = "Резервная стабильная версия",
                    recommended = false,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-1.21.100-arm64.apk"
                )
            )
        }
    }

    fun getCachedApkForVersion(version: String): File? {
        val safe = version.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val direct = File(apkCacheDir, "Minecraft-Bedrock-$safe.apk")
        if (direct.exists() && direct.length() > 1_000_000L) return direct
        return apkCacheDir.listFiles()
            ?.firstOrNull { it.isFile && it.name.endsWith(".apk", true) && it.name.contains(safe) && it.length() > 1_000_000L }
    }

    fun listCachedApks(): List<File> =
        apkCacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk", true) }?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun clearCachedApks(): Int {
        var count = 0
        apkCacheDir.listFiles()?.forEach {
            if (it.delete()) count++
        }
        LauncherLogger.info("Bedrock", "Очищено кэшированных APK: $count")
        return count
    }

    suspend fun downloadBedrockApk(
        version: String,
        downloadUrl: String,
        onProgress: (SyncProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        require(downloadUrl.startsWith("http://") || downloadUrl.startsWith("https://")) {
            "Укажите корректную ссылку на APK в настройках или выберите локальный файл .apk"
        }

        val safe = version.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(apkCacheDir, "Minecraft-Bedrock-$safe.apk")
        val tmp = File(apkCacheDir, "Minecraft-Bedrock-$safe.apk.part")

        onProgress(SyncProgress(true, "download", "Подключение к серверу загрузки Bedrock $version...", 2))
        LauncherLogger.info("Bedrock", "Загрузка Minecraft Bedrock $version из $downloadUrl")

        val req = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", "LesonOS-Launcher-Mobile")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException(
                    "Файл APK недоступен (HTTP ${resp.code}). Укажите зеркало APK в Настройках, импортируйте .apk с устройства или установите из Google Play."
                )
            }
            val ct = resp.header("Content-Type").orEmpty().lowercase()
            if (ct.contains("text/html")) {
                throw IllegalStateException(
                    "По ссылке отдаётся HTML-страница вместо .apk. Укажите прямую ссылку на APK в Настройках или импортируйте локальный .apk."
                )
            }

            val body = resp.body ?: throw IllegalStateException("Пустой ответ сервера")
            val totalBytes = body.contentLength()
            var downloaded = 0L
            var lastPct = -1

            body.byteStream().use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val pct = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(1, 99) else 50
                        if (pct != lastPct) {
                            lastPct = pct
                            val dlMb = downloaded / (1024f * 1024f)
                            val totStr = if (totalBytes > 0L) String.format(" / %.1f МБ", totalBytes / (1024f * 1024f)) else ""
                            onProgress(
                                SyncProgress(
                                    active = true,
                                    stage = "download",
                                    message = String.format("Скачивание Bedrock %s: %.1f МБ%s", version, dlMb, totStr),
                                    percent = pct
                                )
                            )
                        }
                    }
                }
            }
        }

        if (dest.exists()) dest.delete()
        tmp.renameTo(dest)
        onProgress(SyncProgress(false, "ready", "APK Bedrock $version загружен!", 100))
        LauncherLogger.success("Bedrock", "Загружен APK: ${dest.name} (${dest.length() / (1024 * 1024)} МБ)")
        dest
    }

    suspend fun importLocalApk(uri: Uri): File? = withContext(Dispatchers.IO) {
        val displayName = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        } ?: "Minecraft-Bedrock-local.apk"
        val clean = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val fileName = if (clean.endsWith(".apk", true)) clean else "$clean.apk"
        val dest = File(apkCacheDir, fileName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: return@withContext null
        LauncherLogger.success("Bedrock", "Импортирован локальный APK: ${dest.name}")
        dest
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
    }

    fun promptInstallApk(apkFile: File): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            LauncherLogger.success("Bedrock", "Открыт системный установщик Android для ${apkFile.name}")
            true
        }.getOrElse {
            LauncherLogger.error("Bedrock", "Не удалось открыть установщик: ${it.message}")
            false
        }
    }

    /**
     * Launches Minecraft Bedrock Edition.
     * - autoConnect == false (default!): opens Minecraft Bedrock cleanly with NO forced server auto-connect.
     * - autoConnect == true: passes server address via minecraft://?addExternalServer=...
     */
    fun launchBedrock(serverHost: String, serverPort: Int, autoConnect: Boolean): Boolean {
        if (autoConnect) {
            val deepLink = Uri.parse("minecraft://?addExternalServer=LesonOS-MC|$serverHost:$serverPort")
            LauncherLogger.info("Bedrock", "Запуск Bedrock с автоподключением → $serverHost:$serverPort")
            val ok = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }

        // Standard clean launch without forced auto-connect
        val launchIntent = context.packageManager.getLaunchIntentForPackage(PKG_BEDROCK)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            LauncherLogger.success("Bedrock", "Запущен Minecraft Bedrock Edition (без принудительного автоподключения).")
            return true
        }
        LauncherLogger.warn("Bedrock", "Minecraft Bedrock ($PKG_BEDROCK) не установлен на устройстве.")
        return false
    }

    fun addServerToBedrock(serverName: String, serverHost: String, serverPort: Int = DEFAULT_BEDROCK_PORT): Boolean {
        val cleanName = serverName.replace("|", "-")
        val deepLink = Uri.parse("minecraft://?addExternalServer=$cleanName|$serverHost:$serverPort")
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            LauncherLogger.success("Bedrock", "Передан сервер в Bedrock: $serverHost:$serverPort")
            true
        }.getOrElse {
            LauncherLogger.warn("Bedrock", "Не удалось добавить сервер (Bedrock не установлен): ${it.message}")
            false
        }
    }
}
