package com.lesonos.launcher.ui.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lesonos.launcher.engine.GooglePlayBedrockInstaller
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.theme.LocalLesonPalette

/**
 * Dialog for signing into a Google account that owns Minecraft Bedrock on Google Play,
 * modeled after LeviLauncher-Android v1.7.0+ (#451) & Aurora Store EmbeddedSetup flow.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GooglePlayAuthDialog(
    state: LauncherUiState,
    onDismiss: () -> Unit,
    onSubmitToken: (email: String, token: String) -> Unit,
    onLogoutPlay: () -> Unit
) {
    val palette = LocalLesonPalette.current
    var modeTab by remember { mutableIntStateOf(0) } // 0 = WebView Google Sign-In, 1 = Manual Email + AAS/OAuth Token
    var email by remember { mutableStateOf(state.googlePlayAccount?.email.orEmpty()) }
    var manualToken by remember { mutableStateOf("") }
    var capturedToken by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.primary,
        unfocusedBorderColor = palette.border,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = palette.primary,
        unfocusedLabelColor = palette.textDim,
        cursorColor = palette.primary
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xF5111116))
                .border(1.dp, palette.borderPrimary, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Google Play Установщик",
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.glass)
                            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", color = palette.text, fontSize = 14.sp)
                    }
                }

                Text(
                    text = "Войдите в Google-аккаунт с купленной лицензией Minecraft Bedrock Edition, чтобы скачивать официальные Split-APK напрямую из Google Play.",
                    color = palette.textDim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )

                state.googlePlayAccount?.let { acc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.glass)
                            .border(1.dp, palette.success.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Подключён аккаунт Google Play", color = palette.success, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(acc.email, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = "Выйти",
                            color = palette.danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(onClick = onLogoutPlay)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlayModeChip("Вход через Google", modeTab == 0, Modifier.weight(1f)) { modeTab = 0 }
                    PlayModeChip("Ввод токена вручную", modeTab == 1, Modifier.weight(1f)) { modeTab = 1 }
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Google Email (с лицензией Minecraft)") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!state.googlePlayError.isNullOrBlank()) {
                    Text(
                        text = state.googlePlayError,
                        color = palette.danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (state.googlePlayLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = palette.primary, modifier = Modifier.size(28.dp))
                    }
                } else if (modeTab == 0) {
                    if (capturedToken != null) {
                        Text(
                            text = "Токен Google получен! Проверьте Email выше и нажмите «Подключить Google Play».",
                            color = palette.success,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        NeonPrimaryButton(
                            text = "ПОДКЛЮЧИТЬ GOOGLE PLAY",
                            onClick = { onSubmitToken(email, capturedToken.orEmpty()) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        webViewClient = object : WebViewClient() {
                                            private fun checkCookies(url: String?) {
                                                val cookies = CookieManager.getInstance().getCookie(url ?: return).orEmpty()
                                                val oauthPair = cookies.split(";")
                                                    .map { it.trim() }
                                                    .firstOrNull { it.startsWith("oauth_token=") }
                                                val token = oauthPair?.substringAfter("oauth_token=")?.trim()
                                                if (!token.isNullOrBlank() && capturedToken == null) {
                                                    capturedToken = token
                                                    if (email.contains("@")) {
                                                        onSubmitToken(email, token)
                                                    }
                                                }
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                super.onPageFinished(view, url)
                                                checkCookies(url)
                                            }

                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                checkCookies(request?.url?.toString())
                                                return false
                                            }
                                        }
                                        loadUrl(GooglePlayBedrockInstaller.EMBEDDED_SETUP_URL)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(360.dp)
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it },
                        label = { Text("AAS-токен (aas_et/...) или OAuth-токен") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(2.dp))
                    NeonPrimaryButton(
                        text = "ПОДКЛЮЧИТЬ GOOGLE PLAY",
                        onClick = { onSubmitToken(email, manualToken) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayModeChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (active) palette.primary.copy(alpha = 0.16f) else palette.glass)
            .border(1.dp, if (active) palette.primary else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) palette.primary else palette.textDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
