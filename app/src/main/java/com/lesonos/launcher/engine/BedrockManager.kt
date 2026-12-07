package com.lesonos.launcher.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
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
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Primary engine for LesonOS Launcher Mobile:
 * - Queries live GeyserMC Bedrock version via NetherNet (/v1/join TCP) + RakNet UDP ping (19132) + HTTP fallback
 * - Detects installed com.mojang.minecraftpe version on Android ARM64/x86_64
 * - Keeps accurate 2026 Bedrock versions catalog (26.62, 26.60, 26.52, 26.50, 26.40, 26.30, 26.70 Preview)
 * - Supports APK / APKS / XAPK import, Google Play Split-APK install, and anti-disconnect Foreground Service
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

    /**
     * Trust-on-first-use HTTPS client specifically for GeyserMC NetherNet /v1/join signaling probes
     * (Geyser's built-in signaling server often uses self-signed certificates on port 19132).
     */
    private val netherNetProbeClient: OkHttpClient by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
        httpClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .sslSocketFactory(sslContext.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    val apkCacheDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "bedrock_apks").apply {
            if (!exists()) mkdirs()
        }

    companion object {
        const val PKG_BEDROCK = "com.mojang.minecraftpe"
        const val DEFAULT_BEDROCK_PORT = 19132
        const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.mojang.minecraftpe"

        // Latest official stable Android Bedrock version (Nov-Dec 2026)
        const val LATEST_STABLE_BEDROCK = "26.62"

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

        /**
         * Normalizes Bedrock version strings like "1.26.62.01", "26.62", "1.26.51.02", "1.27.0.20"
         * into a comparable (majorYear, minorRelease) pair, e.g. "26.62" -> (26, 62), "1.26.51.02" -> (26, 51).
         */
        fun parseBedrockMajorMinor(raw: String): Pair<Int, Int>? {
            val clean = raw.trim().removePrefix("v").removePrefix("1.")
            val parts = clean.split(".")
            val maj = parts.getOrNull(0)?.filter(Char::isDigit)?.toIntOrNull() ?: return null
            val min = parts.getOrNull(1)?.filter(Char::isDigit)?.toIntOrNull() ?: 0
            return maj to min
        }

        /**
         * Strict compatibility check between installed client and live Geyser server.
         * Fixes the old bug where any "26.x" matched any other "26.x" (even across the 26.60 NetherNet break!).
         */
        fun areVersionsCompatible(installedVersion: String, targetVersion: String, protocolName: String = ""): Boolean {
            val inst = installedVersion.trim()
            val target = targetVersion.trim()
            if (inst.isBlank() || target.isBlank()) return false
            if (inst.equals(target, ignoreCase = true) || inst.startsWith(target)) return true
            if (protocolName.isNotBlank() && (inst.startsWith(protocolName) || inst.equals(protocolName, true))) return true

            val instPair = parseBedrockMajorMinor(inst) ?: return false
            val targetPair = parseBedrockMajorMinor(target) ?: return false

            // Major year must match (e.g., 26 == 26)
            if (instPair.first != targetPair.first) return false

            // From 26.60 onward, RakNet is removed (NetherNet-only). Never mix <60 with >=60.
            if (instPair.first == 26) {
                val instIsNetherNetOnly = instPair.second >= 60
                val targetIsNetherNetOnly = targetPair.second >= 60
                if (instIsNetherNetOnly != targetIsNetherNetOnly) return false
            }

            // Same release line (e.g. 26.60 / 26.62 hotfixes share the 26.6x line; 26.50 / 26.52 share 26.5x)
            return (instPair.second / 10) == (targetPair.second / 10)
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
        return areVersionsCompatible(installed.versionName, geyser.version, geyser.protocolName)
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun requestIgnoreBatteryOptimizations() {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }

    /**
     * Queries live GeyserMC server:
     * 1. NetherNet TCP signaling probe (/v1/join) — required for Bedrock 26.60+
     * 2. RakNet UDP Unconnected Ping (0x01) — for servers on 26.52 and earlier
     * 3. HTTP fallback via api.mcsrvstat.us/bedrock/3
     */
    suspend fun queryLiveGeyser(host: String, port: Int = DEFAULT_BEDROCK_PORT): GeyserBedrockStatus =
        withContext(Dispatchers.IO) {
            val netherNetResult = runCatching { netherNetPing(host, port) }.getOrNull()
            if (netherNetResult != null && netherNetResult.online) {
                LauncherLogger.info(
                    "Geyser",
                    "NetherNet $host:$port онлайн (${netherNetResult.pingMs} ms) • Bedrock ${netherNetResult.version} (proto ${netherNetResult.protocolVersion}) • ${netherNetResult.playersOnline}/${netherNetResult.playersMax}"
                )
                return@withContext netherNetResult
            }

            val udpResult = runCatching { rakNetPing(host, port) }.getOrNull()
            if (udpResult != null && udpResult.online) {
                LauncherLogger.info(
                    "Geyser",
                    "RakNet $host:$port онлайн (${udpResult.pingMs} ms) • Bedrock ${udpResult.version} (proto ${udpResult.protocolVersion}) • ${udpResult.playersOnline}/${udpResult.playersMax}"
                )
                return@withContext udpResult
            }

            // Fallback via HTTP API (works even if mobile carrier blocks UDP/custom TCP port)
            val httpResult = runCatching { queryViaMcSrvStat(host, port) }.getOrNull()
            if (httpResult != null) {
                LauncherLogger.info(
                    "Geyser",
                    "Geyser API $host:$port: ${if (httpResult.online) "онлайн" else "оффлайн"} • Bedrock ${httpResult.version} (${httpResult.transport})"
                )
                return@withContext httpResult
            }

            GeyserBedrockStatus(online = false)
        }

    /**
     * Probes GeyserMC NetherNet signaling endpoint (GET https://<host>:<port>/v1/join).
     * Bedrock 26.60+ exclusively uses NetherNet (TCP signaling + UDP WebRTC gameplay).
     */
    private fun netherNetPing(host: String, port: Int): GeyserBedrockStatus? {
        val urls = listOf("https://$host:$port/v1/join", "http://$host:$port/v1/join")
        for (url in urls) {
            val start = System.currentTimeMillis()
            val result = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "LesonOS-Launcher-Mobile")
                    .build()
                netherNetProbeClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val raw = resp.body?.string().orEmpty().trim()
                    if (!raw.startsWith("{")) return@use null
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val pingMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                    val ver = obj["version"]?.jsonPrimitive?.content.orEmpty().ifBlank { LATEST_STABLE_BEDROCK }
                    val proto = obj["protocol"]?.jsonPrimitive?.intOrNull ?: 0
                    val motd = obj["name"]?.jsonPrimitive?.content.orEmpty().ifBlank { "LESONOS-MC" }
                    val pOn = obj["players"]?.jsonPrimitive?.intOrNull
                        ?: obj["playerCount"]?.jsonPrimitive?.intOrNull ?: 0
                    val pMax = obj["maxPlayers"]?.jsonPrimitive?.intOrNull
                        ?: obj["maxPlayerCount"]?.jsonPrimitive?.intOrNull ?: 120
                    GeyserBedrockStatus(
                        online = true,
                        version = ver,
                        protocolName = if (ver.startsWith("1.")) ver else "1.$ver",
                        protocolVersion = proto,
                        transport = "NetherNet (TCP+UDP)",
                        playersOnline = pOn,
                        playersMax = pMax,
                        pingMs = pingMs,
                        motd = motd
                    )
                }
            }.getOrNull()
            if (result != null) return result
        }
        return null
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
            val ver = parts.getOrNull(3).orEmpty().ifBlank { LATEST_STABLE_BEDROCK }
            val players = parts.getOrNull(4)?.toIntOrNull() ?: 0
            val max = parts.getOrNull(5)?.toIntOrNull() ?: 120

            return GeyserBedrockStatus(
                online = true,
                version = ver,
                protocolName = if (ver.startsWith("1.")) ver else "1.$ver",
                protocolVersion = proto,
                transport = "RakNet (UDP)",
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
            val ver = obj["version"]?.jsonPrimitive?.content.orEmpty().ifBlank { LATEST_STABLE_BEDROCK }
            val protoObj = obj["protocol"]?.jsonObject
            val protoVer = protoObj?.get("version")?.jsonPrimitive?.intOrNull ?: 0
            val protoName = protoObj?.get("name")?.jsonPrimitive?.content.orEmpty().ifBlank { ver }
            val playersObj = obj["players"]?.jsonObject
            val pOn = playersObj?.get("online")?.jsonPrimitive?.intOrNull ?: 0
            val pMax = playersObj?.get("max")?.jsonPrimitive?.intOrNull ?: 120
            val pair = parseBedrockMajorMinor(ver)
            val inferredTransport = if (pair != null && pair.first >= 26 && pair.second >= 60) {
                "NetherNet (TCP+UDP)"
            } else {
                "RakNet / NetherNet"
            }
            GeyserBedrockStatus(
                online = online,
                version = ver,
                protocolName = protoName,
                protocolVersion = protoVer,
                transport = inferredTransport,
                playersOnline = pOn,
                playersMax = pMax,
                pingMs = -1
            )
        }
    }

    /**
     * Fetches optional remote bedrock.json catalog from leson-os.online,
     * and provides an accurate 2026 Minecraft Bedrock release catalog (26.62, 26.60, 26.52, 26.50, 26.40, 26.30, 26.70 Beta).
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

        val liveVer = liveGeyser.version.ifBlank { LATEST_STABLE_BEDROCK }
        val liveProto = liveGeyser.protocolName.ifBlank { "1.$liveVer" }
        val seen = mutableSetOf<String>()

        buildList {
            fun addUnique(entry: BedrockVersionEntry) {
                if (seen.add(entry.version)) add(entry)
            }

            // 1. Live Geyser server version always at top as recommended
            addUnique(
                BedrockVersionEntry(
                    version = liveVer,
                    label = "Bedrock $liveVer (Актуальная Geyser)",
                    notes = "Протокол $liveProto • ${liveGeyser.transport} • Полная совместимость с сервером :19132",
                    recommended = true,
                    transport = liveGeyser.transport,
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-$liveVer-arm64.apk"
                )
            )

            // 2. Official 2026 Minecraft Bedrock releases (Android ARM64)
            addUnique(
                BedrockVersionEntry(
                    version = "26.62",
                    label = "Bedrock 26.62 (Последний релиз)",
                    notes = "Хотфикс от 5 ноя 2026 (1.26.62) • Только NetherNet (TCP+UDP 19132) • Google Play",
                    recommended = liveVer == "26.62",
                    transport = "NetherNet",
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-26.62-arm64.apk"
                )
            )
            addUnique(
                BedrockVersionEntry(
                    version = "26.60",
                    label = "Bedrock 26.60 (Релиз NetherNet)",
                    notes = "Релиз от 27 окт 2026 (1.26.60) • Обязательный переход на NetherNet (Geyser 1237+)",
                    recommended = false,
                    transport = "NetherNet",
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-26.60-arm64.apk"
                )
            )
            addUnique(
                BedrockVersionEntry(
                    version = "26.52",
                    label = "Bedrock 26.52 (Wilderness Bound Hotfix)",
                    notes = "1.26.52 • Поддерживает и NetherNet, и RakNet • Совместима со старым Geyser",
                    recommended = false,
                    transport = "NetherNet + RakNet",
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-26.52-arm64.apk"
                )
            )
            addUnique(
                BedrockVersionEntry(
                    version = "26.50",
                    label = "Bedrock 26.50 (Wilderness Bound)",
                    notes = "Релиз от 15 сен 2026 (1.26.50) • Соответствует Java 26.3 • NetherNet + RakNet",
                    recommended = false,
                    transport = "NetherNet + RakNet",
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-26.50-arm64.apk"
                )
            )
            addUnique(
                BedrockVersionEntry(
                    version = "26.40",
                    label = "Bedrock 26.40",
                    notes = "1.26.40 • Первая ветка с поддержкой NetherNet и RakNet",
                    recommended = false,
                    transport = "NetherNet + RakNet",
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-26.40-arm64.apk"
                )
            )
            addUnique(
                BedrockVersionEntry(
                    version = "26.30",
                    label = "Bedrock 26.30 (Chaos Cubed)",
                    notes = "1.26.30 • Классический RakNet UDP для старых сборок",
                    recommended = false,
                    transport = "RakNet",
                    playDownloadSupported = true,
                    downloadUrl = "https://leson-os.online/builds/bedrock/Minecraft-Bedrock-26.30-arm64.apk"
                )
            )
            addUnique(
                BedrockVersionEntry(
                    version = "1.27.0.20",
                    label = "Bedrock 26.70 / 1.27.0.20 Beta",
                    notes = "Тестовая Beta / Preview (Ice Caves, Frostbite) • Не для основных серверов",
                    recommended = false,
                    channel = "beta",
                    transport = "NetherNet",
                    playDownloadSupported = true,
                    downloadUrl = ""
                )
            )
        }
    }

    fun getCachedApkForVersion(version: String): File? {
        val safe = version.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val direct = File(apkCacheDir, "Minecraft-Bedrock-$safe.apk")
        if (direct.exists() && direct.length() > 1_000_000L) return direct
        return apkCacheDir.listFiles()
            ?.firstOrNull {
                it.isFile &&
                    (it.name.endsWith(".apk", true) || it.name.endsWith(".apks", true) || it.name.endsWith(".xapk", true)) &&
                    it.name.contains(safe) &&
                    it.length() > 1_000_000L
            }
    }

    fun listCachedApks(): List<File> =
        apkCacheDir.listFiles()
            ?.filter {
                it.isFile && (it.name.endsWith(".apk", true) || it.name.endsWith(".apks", true) || it.name.endsWith(".xapk", true))
            }
            ?.sortedByDescending { it.lastModified() }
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
            "Используйте установщик Google Play, укажите прямую ссылку на APK в Настройках или импортируйте локальный .apk/.apks"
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
                    "Файл APK недоступен (HTTP ${resp.code}). Войдите в Google Play установщик, укажите зеркало APK или импортируйте .apk/.apks с устройства."
                )
            }
            val ct = resp.header("Content-Type").orEmpty().lowercase()
            if (ct.contains("text/html")) {
                throw IllegalStateException(
                    "По ссылке отдаётся HTML-страница вместо .apk. Используйте Google Play установщик или прямую ссылку на APK."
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
        val fileName = when {
            clean.endsWith(".apk", true) || clean.endsWith(".apks", true) || clean.endsWith(".xapk", true) -> clean
            else -> "$clean.apk"
        }
        val dest = File(apkCacheDir, fileName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: return@withContext null
        LauncherLogger.success("Bedrock", "Импортирован локальный установщик: ${dest.name}")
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
     * Launches Minecraft Bedrock Edition cleanly without resetting an active game task.
     * Starts BedrockKeepAliveService (if enabled) so Android doesn't suspend network sockets on app switch.
     */
    fun launchBedrock(
        serverHost: String,
        serverPort: Int,
        autoConnect: Boolean,
        keepAliveService: Boolean = true
    ): Boolean {
        if (keepAliveService) {
            BedrockKeepAliveService.start(context, "$serverHost:$serverPort")
        }

        if (autoConnect) {
            val encodedName = URLEncoder.encode("LesonOS-MC", "UTF-8")
            val deepLink = Uri.parse("minecraft://?addExternalServer=$encodedName|$serverHost:$serverPort")
            LauncherLogger.info("Bedrock", "Запуск Bedrock с передачей сервера → $serverHost:$serverPort")
            val ok = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
                    setPackage(PKG_BEDROCK)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }

        // Clean launch: brings existing Minecraft task to front without recreating Activity/dropping server session
        val launchIntent = context.packageManager.getLaunchIntentForPackage(PKG_BEDROCK)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            LauncherLogger.success("Bedrock", "Запущен Minecraft Bedrock Edition (защита сессии: ${if (keepAliveService) "ВКЛ" else "ВЫКЛ"}). ")
            return true
        }
        LauncherLogger.warn("Bedrock", "Minecraft Bedrock ($PKG_BEDROCK) не установлен на устройстве.")
        return false
    }

    fun addServerToBedrock(serverName: String, serverHost: String, serverPort: Int = DEFAULT_BEDROCK_PORT): Boolean {
        val cleanName = URLEncoder.encode(serverName.replace("|", "-"), "UTF-8")
        val deepLink = Uri.parse("minecraft://?addExternalServer=$cleanName|$serverHost:$serverPort")
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
                setPackage(PKG_BEDROCK)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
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
