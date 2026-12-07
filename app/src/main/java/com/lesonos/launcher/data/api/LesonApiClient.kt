package com.lesonos.launcher.data.api

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lesonos.launcher.BuildConfig
import com.lesonos.launcher.data.model.Account
import com.lesonos.launcher.data.model.AccountType
import com.lesonos.launcher.data.model.ActivityStats
import com.lesonos.launcher.data.model.AppUpdateInfo
import com.lesonos.launcher.data.model.AuthResult
import com.lesonos.launcher.data.model.DistributionRoot
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.data.model.NewsItem
import com.lesonos.launcher.data.model.ServerStatus
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class LesonApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    companion object {
        const val SITE_URL = BuildConfig.SITE_URL
        const val DISTRO_URL = BuildConfig.DISTRO_URL
        const val RSS_URL = BuildConfig.RSS_URL
        const val GITHUB_REPO = BuildConfig.GITHUB_REPO

        private val ALLOWED_DOMAINS = setOf("leson-os.online", "eu.leson-os.online")

        fun offlineUuidV3(username: String): String {
            return UUID.nameUUIDFromBytes("OfflinePlayer:$username".toByteArray(Charsets.UTF_8)).toString()
        }

        fun avatarUrl(username: String): String {
            val enc = URLEncoder.encode(username, "UTF-8")
            return "$SITE_URL/get_avatar.php?username=$enc"
        }

        fun skinProxyUrl(username: String): String {
            val enc = URLEncoder.encode(username, "UTF-8")
            return "$SITE_URL/skin_api.php?mode=proxy&username=$enc"
        }

        fun fallbackServers(): List<DistroServer> = listOf(
            DistroServer(
                id = "LesonOS-Main-RU",
                name = "LesonOS-MC • Основной (RU)",
                description = "Прямое подключение для РФ и СНГ через GeyserMC (порт 19132, NetherNet TCP+UDP). Vanilla+, Анархия, Хаб, GunGame и Мини-игры.",
                icon = "$SITE_URL/launcher/icons/icon2-128.png",
                version = "26.62",
                address = "leson-os.online",
                bedrockPort = 19132,
                minecraftVersion = "26.3",
                mainServer = true,
                autoconnect = false
            ),
            DistroServer(
                id = "LesonOS-Main-EU",
                name = "LesonOS-MC • Европа / Global",
                description = "Международный маршрут через EU-шлюз GeyserMC (порт 19132, NetherNet TCP+UDP). Vanilla+, Анархия, Хаб, GunGame и Мини-игры.",
                icon = "$SITE_URL/launcher/icons/icon2-128.png",
                version = "26.62",
                address = "eu.leson-os.online",
                bedrockPort = 19132,
                minecraftVersion = "26.3",
                mainServer = false,
                autoconnect = false
            )
        )
    }

    suspend fun loginLeson(username: String, password: String, code: String = ""): AuthResult =
        withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().apply {
                    put("username", username.trim())
                    put("password", password)
                    put("code", code.trim())
                }.toString()

                val req = Request.Builder()
                    .url("$SITE_URL/launcher_auth.php")
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Accept", "application/json")
                    .header("User-Agent", "LesonOS-Launcher-Mobile/${BuildConfig.VERSION_NAME}")
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                        ?: return@withContext AuthResult.Error("Некорректный ответ сервера (${resp.code})")

                    val ok = obj["success"]?.jsonPrimitive?.booleanOrNull == true
                    if (ok) {
                        val user = obj["username"]?.jsonPrimitive?.content ?: username.trim()
                        val uuid = obj["uuid"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                            ?: offlineUuidV3(user)
                        val rank = obj["rank"]?.jsonPrimitive?.content ?: "default"
                        val coins = obj["coins"]?.jsonPrimitive?.intOrNull ?: 0
                        val avatar = obj["avatar"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                            ?: avatarUrl(user)

                        val account = Account(
                            type = AccountType.LESONOS,
                            username = user,
                            displayName = user,
                            uuid = uuid,
                            accessToken = "offline",
                            rank = rank,
                            coins = coins,
                            avatar = avatar
                        )
                        LauncherLogger.success("Auth", "Вход выполнен: $user ($rank, $coins LC)")
                        return@withContext AuthResult.Success(account)
                    }

                    val require2fa = obj["require_2fa"]?.jsonPrimitive?.booleanOrNull == true
                    val message = obj["message"]?.jsonPrimitive?.content ?: "Ошибка авторизации"
                    if (require2fa) {
                        val method = obj["method"]?.jsonPrimitive?.content ?: "email"
                        val masked = obj["email_masked"]?.jsonPrimitive?.content
                        LauncherLogger.info("Auth", "Требуется 2FA ($method) для $username")
                        return@withContext AuthResult.Require2FA(method, masked, message)
                    }
                    LauncherLogger.warn("Auth", "Отказ входа: $message")
                    AuthResult.Error(message)
                }
            } catch (e: Exception) {
                LauncherLogger.error("Auth", "Сбой сети: ${e.message}")
                AuthResult.Error("Нет связи с leson-os.online: ${e.localizedMessage ?: e.message}")
            }
        }

    suspend fun fetchDistribution(): DistributionRoot = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(DISTRO_URL)
                .header("Accept", "application/json")
                .header("User-Agent", "LesonOS-Launcher-Mobile/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
                val raw = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<DistributionRoot>(raw)
                // Strictly keep ONLY the 2 official MC 26.3 domains (NO 1.21.11!)
                val filtered = parsed.servers.filter { srv ->
                    srv.address.lowercase() in ALLOWED_DOMAINS &&
                        !srv.minecraftVersion.contains("1.21.11") &&
                        !srv.version.contains("1.21.11")
                }
                val resultServers = if (filtered.isNotEmpty()) filtered else fallbackServers()
                LauncherLogger.info(
                    "Distro",
                    "Загружен distribution.json v${parsed.version}: ${resultServers.size} серверов (MC 26.3 Fabric)."
                )
                parsed.copy(servers = resultServers)
            }
        } catch (e: Exception) {
            LauncherLogger.warn("Distro", "Использую резервный список серверов: ${e.message}")
            DistributionRoot(servers = fallbackServers())
        }
    }

    suspend fun fetchServerStatus(): ServerStatus = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$SITE_URL/server_status.php")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(raw).jsonObject
                val online = obj["online"]?.jsonPrimitive?.booleanOrNull
                    ?: (obj["status"]?.jsonPrimitive?.content == "online")
                val players = obj["players"]?.jsonPrimitive?.intOrNull
                    ?: obj["online_players"]?.jsonPrimitive?.intOrNull ?: 0
                val max = obj["max"]?.jsonPrimitive?.intOrNull
                    ?: obj["max_players"]?.jsonPrimitive?.intOrNull ?: 120
                ServerStatus(online = online, players = players, max = max)
            }
        } catch (_: Exception) {
            ServerStatus(online = false, players = 0, max = 120)
        }
    }

    suspend fun fetchNews(): List<NewsItem> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(RSS_URL)
                .header("Accept", "application/rss+xml, application/xml, text/xml")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val xml = resp.body?.string().orEmpty()
                parseRss(xml)
            }
        } catch (e: Exception) {
            LauncherLogger.warn("News", "Не удалось загрузить RSS: ${e.message}")
            emptyList()
        }
    }

    private fun parseRss(xml: String): List<NewsItem> {
        val items = mutableListOf<NewsItem>()
        val itemRegex = Regex("<item>([\\s\\S]*?)</item>", RegexOption.IGNORE_CASE)
        for (match in itemRegex.findAll(xml)) {
            val block = match.groupValues[1]
            fun pick(tag: String): String {
                val r = Regex("<$tag[^>]*>([\\s\\S]*?)</$tag>", RegexOption.IGNORE_CASE)
                val raw = r.find(block)?.groupValues?.get(1) ?: ""
                return raw.replace(Regex("<!\\[CDATA\\[([\\s\\S]*?)]]>"), "$1").trim()
            }
            val rawBody = pick("content:encoded").ifBlank { pick("description") }
            val cleanBody = rawBody
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            val title = pick("title")
            if (title.isNotBlank()) {
                items += NewsItem(
                    title = title,
                    tag = pick("dc:creator").ifBlank { "Обновление" },
                    date = pick("pubDate"),
                    link = pick("link").ifBlank { SITE_URL },
                    body = cleanBody
                )
            }
        }
        return items
    }

    suspend fun fetchActivityStats(username: String): ActivityStats = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$SITE_URL/activity_api.php?action=leaderboard&limit=50")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty().trim()
                if (!raw.startsWith("{")) return@withContext ActivityStats(available = false)
                val obj = json.parseToJsonElement(raw).jsonObject
                val board = obj["leaderboard"]?.jsonArray ?: return@withContext ActivityStats(available = true)
                val found = board.firstOrNull { el ->
                    el.jsonObject["username"]?.jsonPrimitive?.content.equals(username, ignoreCase = true)
                }?.jsonObject
                if (found != null) {
                    ActivityStats(
                        points = found["points"]?.jsonPrimitive?.intOrNull ?: 0,
                        rankPos = found["pos"]?.jsonPrimitive?.intOrNull,
                        available = true
                    )
                } else {
                    ActivityStats(points = 0, rankPos = null, available = true)
                }
            }
        } catch (_: Exception) {
            ActivityStats(available = false)
        }
    }

    suspend fun fetchSkinBitmap(username: String): Bitmap? = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<String>()
        try {
            val enc = URLEncoder.encode(username, "UTF-8")
            val infoReq = Request.Builder()
                .url("$SITE_URL/skin_api.php?username=$enc")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(infoReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.startsWith("{")) {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val relUrl = obj["url"]?.jsonPrimitive?.content
                    if (!relUrl.isNullOrBlank()) {
                        val full = if (relUrl.startsWith("http")) relUrl else "$SITE_URL$relUrl"
                        candidates += full
                    }
                }
            }
        } catch (_: Exception) {
        }
        candidates += skinProxyUrl(username)
        candidates += "https://minotar.net/skin/${URLEncoder.encode(username, "UTF-8")}"

        for (url in candidates) {
            try {
                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { resp ->
                    val ct = resp.header("Content-Type").orEmpty()
                    if (resp.isSuccessful && (ct.contains("image") || url.contains("minotar"))) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (bmp != null && bmp.width >= 64 && bmp.height >= 32) {
                                return@withContext bmp
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        null
    }

    suspend fun checkGitHubUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LesonOS-Launcher-Mobile/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val tag = obj["tag_name"]?.jsonPrimitive?.content ?: return@withContext null
                val notes = obj["body"]?.jsonPrimitive?.content.orEmpty()
                val assets = obj["assets"]?.jsonArray
                val apkUrl = assets?.firstOrNull {
                    it.jsonObject["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true
                }?.jsonObject?.get("browser_download_url")?.jsonPrimitive?.content
                    ?: obj["html_url"]?.jsonPrimitive?.content.orEmpty()
                val currentClean = BuildConfig.VERSION_NAME.removePrefix("v")
                val remoteClean = tag.removePrefix("v")
                val hasUpdate = compareSemver(remoteClean, currentClean) > 0
                AppUpdateInfo(
                    latestTag = tag,
                    downloadUrl = apkUrl,
                    releaseNotes = notes,
                    hasUpdate = hasUpdate
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun compareSemver(a: String, b: String): Int {
        val pa = a.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val max = maxOf(pa.size, pb.size)
        for (i in 0 until max) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
