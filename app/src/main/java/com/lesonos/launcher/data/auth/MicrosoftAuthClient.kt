package com.lesonos.launcher.data.auth

import com.lesonos.launcher.data.api.LesonApiClient
import com.lesonos.launcher.data.model.Account
import com.lesonos.launcher.data.model.AccountType
import com.lesonos.launcher.data.model.AuthResult
import com.lesonos.launcher.data.store.LauncherLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class MicrosoftAuthClient(private val httpClient: OkHttpClient) {

    companion object {
        const val CLIENT_ID = "00000000402b5328"
        const val REDIRECT_URI = "https://login.live.com/oauth20_desktop.srf"

        fun buildAuthorizeUrl(): String {
            val encRedirect = URLEncoder.encode(REDIRECT_URI, "UTF-8")
            return "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize" +
                "?prompt=select_account&client_id=$CLIENT_ID&response_type=code" +
                "&scope=XboxLive.signin%20offline_access&redirect_uri=$encRedirect"
        }
    }

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun exchangeAuthCode(code: String): AuthResult = withContext(Dispatchers.IO) {
        try {
            LauncherLogger.info("MSAuth", "Обмен кода Microsoft OAuth на токен...")
            // 1. OAuth2 token
            val tokenForm = FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("code", code)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", REDIRECT_URI)
                .add("scope", "XboxLive.signin offline_access")
                .build()
            val tokenJson = postExpectJson("https://login.live.com/oauth20_token.srf", tokenForm)
            val msAccessToken = tokenJson.optString("access_token")
            if (msAccessToken.isBlank()) {
                return@withContext AuthResult.Error("Не удалось получить токен Microsoft")
            }

            // 2. Xbox Live Auth
            val xblBody = JSONObject().apply {
                put("Properties", JSONObject().apply {
                    put("AuthMethod", "RPS")
                    put("SiteName", "user.auth.xboxlive.com")
                    put("RpsTicket", "d=$msAccessToken")
                })
                put("RelyingParty", "http://auth.xboxlive.com")
                put("TokenType", "JWT")
            }
            val xblJson = postJson("https://user.auth.xboxlive.com/user/authenticate", xblBody)
            val xblToken = xblJson.optString("Token")
            val uhs = xblJson.optJSONObject("DisplayClaims")
                ?.optJSONArray("xui")?.optJSONObject(0)?.optString("uhs").orEmpty()
            if (xblToken.isBlank() || uhs.isBlank()) {
                return@withContext AuthResult.Error("Ошибка авторизации Xbox Live")
            }

            // 3. XSTS Token
            val xstsBody = JSONObject().apply {
                put("Properties", JSONObject().apply {
                    put("SandboxId", "RETAIL")
                    put("UserTokens", JSONArray().put(xblToken))
                })
                put("RelyingParty", "rp://api.minecraftservices.com/")
                put("TokenType", "JWT")
            }
            val xstsJson = postJson("https://xsts.auth.xboxlive.com/xsts/authorize", xstsBody)
            val xstsToken = xstsJson.optString("Token")
            if (xstsToken.isBlank()) {
                val xErr = xstsJson.optLong("XErr", 0L)
                val hint = when (xErr) {
                    2148916233L -> "На аккаунте Microsoft не создан профиль Xbox"
                    2148916238L -> "Детский аккаунт Microsoft требует добавления в семью"
                    else -> "Ошибка получения токена XSTS"
                }
                return@withContext AuthResult.Error(hint)
            }

            // 4. Minecraft Access Token
            val mcBody = JSONObject().apply {
                put("identityToken", "XBL3.0 x=$uhs;$xstsToken")
            }
            val mcJson = postJson(
                "https://api.minecraftservices.com/authentication/login_with_xbox",
                mcBody
            )
            val mcAccessToken = mcJson.optString("access_token")
            if (mcAccessToken.isBlank()) {
                return@withContext AuthResult.Error("Ошибка получения Minecraft токена")
            }

            // 5. Minecraft Profile
            val profReq = Request.Builder()
                .url("https://api.minecraftservices.com/minecraft/profile")
                .header("Authorization", "Bearer $mcAccessToken")
                .build()
            val profJson = httpClient.newCall(profReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext AuthResult.Error("На этом аккаунте Microsoft нет лицензии Minecraft Java")
                }
                JSONObject(resp.body?.string().orEmpty())
            }

            val mcName = profJson.optString("name")
            val rawId = profJson.optString("id")
            if (mcName.isBlank() || rawId.isBlank()) {
                return@withContext AuthResult.Error("Профиль Minecraft Java не найден")
            }
            val dashedUuid = if (rawId.length == 32) {
                "${rawId.substring(0, 8)}-${rawId.substring(8, 12)}-${rawId.substring(12, 16)}-${rawId.substring(16, 20)}-${rawId.substring(20)}"
            } else rawId

            val account = Account(
                type = AccountType.MICROSOFT,
                username = mcName,
                displayName = mcName,
                uuid = dashedUuid,
                accessToken = mcAccessToken,
                rank = "microsoft",
                coins = 0,
                avatar = LesonApiClient.avatarUrl(mcName)
            )
            LauncherLogger.success("MSAuth", "Вход через Microsoft выполнен: $mcName")
            AuthResult.Success(account)
        } catch (e: Exception) {
            LauncherLogger.error("MSAuth", "Ошибка Microsoft OAuth: ${e.message}")
            AuthResult.Error("Ошибка Microsoft OAuth: ${e.localizedMessage ?: e.message}")
        }
    }

    private fun postExpectJson(url: String, body: FormBody): JSONObject {
        val req = Request.Builder().url(url).post(body).header("Accept", "application/json").build()
        return httpClient.newCall(req).execute().use { JSONObject(it.body?.string().orEmpty()) }
    }

    private fun postJson(url: String, payload: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMedia))
            .header("Accept", "application/json")
            .build()
        return httpClient.newCall(req).execute().use { JSONObject(it.body?.string().orEmpty()) }
    }
}
