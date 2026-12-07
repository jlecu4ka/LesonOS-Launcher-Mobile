package com.lesonos.launcher.engine

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.aurora.gplayapi.helpers.AppDetailsHelper
import com.aurora.gplayapi.helpers.AuthHelper
import com.aurora.gplayapi.helpers.PurchaseHelper
import com.lesonos.launcher.data.model.GooglePlayAccount
import com.lesonos.launcher.data.model.SyncProgress
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Google Play Downloader & Split-APK Installer for Minecraft Bedrock Edition (com.mojang.minecraftpe).
 * Inspired by LeviLauncher-Android v1.7.0+ (#451) using AuroraOSS GPlayAPI + Android PackageInstaller.Session.
 *
 * Requires a Google account that legitimately owns Minecraft Bedrock Edition on Google Play.
 */
class GooglePlayBedrockInstaller(
    private val context: Context,
    private val httpClient: OkHttpClient
) {

    data class PlayAppSummary(
        val versionName: String,
        val versionCode: Int,
        val offerType: Int,
        val isInstalledOwned: Boolean
    )

    data class PlayDownloadResult(
        val versionName: String,
        val versionCode: Int,
        val apkFiles: List<File>
    )

    val playDownloadsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "gplay_bedrock").apply {
            if (!exists()) mkdirs()
        }

    companion object {
        const val EMBEDDED_SETUP_URL = "https://accounts.google.com/EmbeddedSetup"
        private const val GOOGLE_AUTH_URL = "https://android.clients.google.com/auth"
        private const val GPLAY_SERVICE = "ac2dm"
        private const val PLAY_APP_PACKAGE = "com.google.android.gms"
        private const val PLAY_APP_SIG = "38918a453d07199354f8b19af05ec6562ced5788"
    }

    /**
     * Exchanges the OAuth2 cookie token from https://accounts.google.com/EmbeddedSetup
     * for a persistent Google Play AAS token (aas_et/...).
     */
    suspend fun exchangeOAuthTokenForAas(
        email: String,
        oauthToken: String
    ): Result<GooglePlayAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanEmail = email.trim()
            val cleanToken = oauthToken.trim()
            require(cleanEmail.contains("@")) { "Укажите корректный Google Email." }
            require(cleanToken.isNotBlank()) { "Пустой OAuth-токен Google." }

            // If user already supplied an AAS token directly (starts with "aas_et/"), validate via AuthHelper
            val finalAas = if (cleanToken.startsWith("aas_et/")) {
                cleanToken
            } else {
                val form = FormBody.Builder()
                    .add("Email", cleanEmail)
                    .add("Token", cleanToken)
                    .add("ACCESS_TOKEN", "1")
                    .add("service", GPLAY_SERVICE)
                    .add("app", PLAY_APP_PACKAGE)
                    .add("client_sig", PLAY_APP_SIG)
                    .add("get_accountid", "1")
                    .add("droidguard_results", "null")
                    .build()

                val req = Request.Builder()
                    .url(GOOGLE_AUTH_URL)
                    .post(form)
                    .header("User-Agent", "GoogleAuth/1.4")
                    .build()

                val body = httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Google Auth HTTP ${resp.code}: ${raw.take(180)}")
                    }
                    raw
                }

                val map = body.lines()
                    .mapNotNull { line ->
                        val idx = line.indexOf('=')
                        if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                    }
                    .toMap()

                map["Token"]?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException(
                        "Google не выдал AAS-токен (${map["Error"] ?: "проверьте вход"})."
                    )
            }

            // Quick verification that AuthHelper can build a valid session
            AuthHelper.build(cleanEmail, finalAas)
            LauncherLogger.success("GooglePlay", "Авторизация Google Play выполнена: $cleanEmail")
            GooglePlayAccount(email = cleanEmail, aasToken = finalAas)
        }
    }

    /**
     * Fetches the latest available Minecraft Bedrock Edition info directly from Google Play.
     */
    suspend fun fetchPlayMinecraftInfo(account: GooglePlayAccount): Result<PlayAppSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val authData = AuthHelper.build(account.email, account.aasToken)
                val app = AppDetailsHelper(authData).getAppByPackageName(BedrockManager.PKG_BEDROCK)
                LauncherLogger.info(
                    "GooglePlay",
                    "Google Play: ${app.displayName} v${app.versionName} (code ${app.versionCode})"
                )
                PlayAppSummary(
                    versionName = app.versionName.ifBlank { "26.62" },
                    versionCode = app.versionCode,
                    offerType = app.offerType,
                    isInstalledOwned = app.isFree || app.offerType >= 0
                )
            }
        }

    /**
     * Downloads Minecraft Bedrock base + split APKs from Google Play for the signed-in account.
     * If [requestedVersionCode] > 0, requests that specific versionCode; otherwise downloads latest.
     */
    suspend fun downloadMinecraftFromPlay(
        account: GooglePlayAccount,
        requestedVersionCode: Int = 0,
        onProgress: (SyncProgress) -> Unit
    ): PlayDownloadResult = withContext(Dispatchers.IO) {
        onProgress(SyncProgress(true, "gplay_auth", "Подключение к Google Play...", 3))
        val authData = AuthHelper.build(account.email, account.aasToken)

        onProgress(SyncProgress(true, "gplay_meta", "Получение данных Minecraft Bedrock из Google Play...", 8))
        val app = AppDetailsHelper(authData).getAppByPackageName(BedrockManager.PKG_BEDROCK)
        val targetCode = if (requestedVersionCode > 0) requestedVersionCode else app.versionCode
        val verLabel = app.versionName.ifBlank { targetCode.toString() }

        onProgress(SyncProgress(true, "gplay_purchase", "Запрос ссылок на Split-APK ($verLabel)...", 14))
        val playFiles = PurchaseHelper(authData).purchase(
            app.packageName,
            targetCode,
            app.offerType
        )

        val apkEntries = playFiles.filter { it.url.isNotBlank() && it.name.endsWith(".apk", ignoreCase = true) }
        if (apkEntries.isEmpty()) {
            throw IllegalStateException(
                "Google Play не вернул APK-файлы. Убедитесь, что на аккаунте ${account.email} куплена лицензия Minecraft Bedrock."
            )
        }

        val sessionDir = File(playDownloadsDir, "v_${verLabel.replace(Regex("[^a-zA-Z0-9._-]"), "_")}_$targetCode").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val totalSize = apkEntries.sumOf { it.size.coerceAtLeast(0L) }
        var downloadedTotal = 0L
        val savedFiles = mutableListOf<File>()

        LauncherLogger.info(
            "GooglePlay",
            "Начата загрузка ${apkEntries.size} Split-APK из Google Play (Bedrock $verLabel, code $targetCode)..."
        )

        for ((idx, entry) in apkEntries.withIndex()) {
            val safeName = entry.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(sessionDir, safeName)
            val req = Request.Builder()
                .url(entry.url)
                .header("User-Agent", "AndroidDownloadManager/14")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Ошибка загрузки ${entry.name} из Google Play (HTTP ${resp.code})")
                }
                val body = resp.body ?: throw IllegalStateException("Пустой поток для ${entry.name}")
                var lastPct = -1
                body.byteStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloadedTotal += read
                            val pct = if (totalSize > 0L) {
                                15 + ((downloadedTotal * 80L) / totalSize).toInt().coerceIn(0, 80)
                            } else {
                                15 + (((idx + 1) * 80) / apkEntries.size)
                            }
                            if (pct != lastPct) {
                                lastPct = pct
                                val dlMb = downloadedTotal / (1024f * 1024f)
                                val totStr = if (totalSize > 0L) String.format(" / %.1f МБ", totalSize / (1024f * 1024f)) else ""
                                onProgress(
                                    SyncProgress(
                                        active = true,
                                        stage = "gplay_download",
                                        message = String.format(
                                            "Google Play (%d/%d): %.1f МБ%s",
                                            idx + 1,
                                            apkEntries.size,
                                            dlMb,
                                            totStr
                                        ),
                                        percent = pct
                                    )
                                )
                            }
                        }
                    }
                }
            }
            savedFiles += dest
        }

        onProgress(SyncProgress(false, "ready", "Google Play: загружено ${savedFiles.size} APK ($verLabel)!", 100))
        LauncherLogger.success("GooglePlay", "Загрузка из Google Play завершена: ${savedFiles.size} файлов.")
        PlayDownloadResult(versionName = verLabel, versionCode = targetCode, apkFiles = savedFiles)
    }

    /**
     * Installs one or multiple Split APKs atomically using Android PackageInstaller.Session.
     * Works for Google Play split bundles AND extracted .apks/.xapk archives.
     */
    suspend fun installSplitApks(
        apkFiles: List<File>,
        onProgress: (SyncProgress) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        val validApks = apkFiles.filter { it.exists() && it.isFile && it.length() > 0L }
        if (validApks.isEmpty()) {
            LauncherLogger.error("Installer", "Нет валидных APK-файлов для установки.")
            return@withContext false
        }

        val packageInstaller = context.packageManager.packageInstaller
        val totalBytes = validApks.sumOf { it.length() }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(totalBytes)
            setAppPackageName(BedrockManager.PKG_BEDROCK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

        var session: PackageInstaller.Session? = null
        return@withContext try {
            val sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            var written = 0L
            for ((idx, apk) in validApks.withIndex()) {
                onProgress(
                    SyncProgress(
                        active = true,
                        stage = "install",
                        message = "Подготовка установки (${idx + 1}/${validApks.size}): ${apk.name}",
                        percent = 95
                    )
                )
                session.openWrite(apk.name, 0, apk.length()).use { out ->
                    FileInputStream(apk).use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                            written += r
                        }
                    }
                    session.fsync(out)
                }
            }

            val callbackIntent = Intent(context, ApkInstallStatusReceiver::class.java)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val statusReceiver = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
            session.commit(statusReceiver.intentSender)
            session.close()
            onProgress(SyncProgress(false, "installing", "Подтвердите установку в системном окне Android", 100))
            LauncherLogger.info("Installer", "Сессия PackageInstaller отправлена (${validApks.size} APK, ${written / (1024 * 1024)} МБ).")
            true
        } catch (e: Exception) {
            runCatching { session?.abandon() }
            LauncherLogger.error("Installer", "Ошибка Split-APK установки: ${e.message}")
            onProgress(SyncProgress(false))
            false
        }
    }

    /**
     * Extracts .apk files from an .apks / .xapk / .zip bundle and installs them via PackageInstaller.Session.
     */
    suspend fun installApksArchive(
        archiveFile: File,
        onProgress: (SyncProgress) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        val extractDir = File(playDownloadsDir, "bundle_${System.currentTimeMillis()}").apply { mkdirs() }
        val extracted = mutableListOf<File>()
        runCatching {
            ZipInputStream(FileInputStream(archiveFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        val outFile = File(extractDir, File(entry.name).name)
                        FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        extracted += outFile
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }.onFailure { err ->
            LauncherLogger.error("Installer", "Не удалось распаковать архив ${archiveFile.name}: ${err.message}")
            return@withContext false
        }

        if (extracted.isEmpty()) {
            LauncherLogger.error("Installer", "Внутри ${archiveFile.name} не найдено .apk файлов.")
            return@withContext false
        }
        installSplitApks(extracted, onProgress)
    }
}
