package com.lesonos.launcher.ui.components

import android.annotation.SuppressLint
import android.net.Uri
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lesonos.launcher.data.auth.MicrosoftAuthClient
import com.lesonos.launcher.data.model.AccountType
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.theme.LocalLesonPalette

@Composable
fun AuthDialog(
    state: LauncherUiState,
    onDismiss: () -> Unit,
    onLoginLeson: (String, String, String) -> Unit,
    onMicrosoftAuthCode: (String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onOpenRegister: () -> Unit
) {
    val palette = LocalLesonPalette.current
    var authTab by remember { mutableIntStateOf(0) } // 0 = LesonOS, 1 = Microsoft
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var twoFaCode by remember { mutableStateOf("") }
    var showMsWebView by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xF5111116))
                .border(1.dp, palette.borderPrimary, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Вход в кабинет LesonOS",
                        color = palette.text,
                        fontSize = 19.sp,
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

                // Clear notice: launcher login ONLY affects launcher profile, NOT in-game Bedrock nickname
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent.copy(alpha = 0.09f))
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Вход влияет только на профиль в самом лаунчере (скин, ранг, LeCoin, активность). В игре Minecraft Bedrock используется ваш реальный аккаунт Microsoft / Xbox Live — зайти под любым или чужим ником через лаунчер нельзя.",
                        color = palette.textDim,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }

                // Auth tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuthTabChip(
                        label = "Аккаунт LesonOS",
                        active = authTab == 0,
                        modifier = Modifier.weight(1f)
                    ) {
                        authTab = 0
                        showMsWebView = false
                    }
                    AuthTabChip(
                        label = "Microsoft (Лицензия)",
                        active = authTab == 1,
                        modifier = Modifier.weight(1f)
                    ) {
                        authTab = 1
                    }
                }

                if (authTab == 0) {
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = palette.border,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = palette.primary,
                        unfocusedLabelColor = palette.textDim,
                        cursorColor = palette.primary
                    )

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Игровой ник на leson-os.online") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Пароль") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (state.twoFaRequired) {
                        val hint = if (state.twoFaMethod == "totp") {
                            "Код Google Authenticator / TOTP"
                        } else {
                            "Код из письма (${state.twoFaEmailMasked ?: "Email"})"
                        }
                        OutlinedTextField(
                            value = twoFaCode,
                            onValueChange = { if (it.length <= 8) twoFaCode = it },
                            label = { Text(hint) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!state.authError.isNullOrBlank()) {
                        Text(
                            text = state.authError,
                            color = palette.danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (state.authLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = palette.primary, modifier = Modifier.size(28.dp))
                        }
                    } else {
                        NeonPrimaryButton(
                            text = if (state.twoFaRequired) "ПОДТВЕРДИТЬ 2FA" else "ВОЙТИ В АККАУНТ",
                            onClick = { onLoginLeson(username, password, twoFaCode) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("Нет аккаунта? ", color = palette.textDim, fontSize = 12.sp)
                        Text(
                            text = "Регистрация на leson-os.online",
                            color = palette.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(onClick = onOpenRegister)
                        )
                    }
                } else {
                    if (!showMsWebView) {
                        Text(
                            text = "Привязка лицензионного профиля Microsoft / Xbox к кабинету лаунчера (OAuth2 → Xbox Live → XSTS). В самом Minecraft Bedrock вход выполняется внутри игры.",
                            color = palette.textDim,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        if (!state.authError.isNullOrBlank()) {
                            Text(text = state.authError, color = palette.danger, fontSize = 12.sp)
                        }
                        if (state.authLoading) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = palette.primary, modifier = Modifier.size(28.dp))
                            }
                        } else {
                            NeonPrimaryButton(
                                text = "ВОЙТИ ЧЕРЕЗ MICROSOFT",
                                onClick = { showMsWebView = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        MicrosoftOAuthWebView(
                            onCodeReceived = { code ->
                                showMsWebView = false
                                onMicrosoftAuthCode(code)
                            },
                            onCancel = { showMsWebView = false }
                        )
                    }
                }

                // Saved Accounts
                if (state.accounts.isNotEmpty() && !showMsWebView) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "СОХРАНЁННЫЕ АККАУНТЫ",
                        color = palette.textMute,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.1.sp
                    )
                    state.accounts.forEach { acc ->
                        val active = state.selectedAccount?.uuid.equals(acc.uuid, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.glass)
                                .border(
                                    1.dp,
                                    if (active) palette.primary else palette.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.displayName,
                                    color = palette.text,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = if (acc.type == AccountType.MICROSOFT) "Microsoft" else "LesonOS • ${acc.rank.uppercase()}",
                                    color = palette.textDim,
                                    fontSize = 11.sp
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (active) {
                                    Text(
                                        text = "Активен",
                                        color = palette.success,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Text(
                                        text = "Выбрать",
                                        color = palette.primary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { onSelectAccount(acc.uuid) }
                                    )
                                }
                                Text(
                                    text = "✕",
                                    color = palette.danger,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { onRemoveAccount(acc.uuid) }
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthTabChip(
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
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) palette.primary else palette.textDim,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MicrosoftOAuthWebView(
    onCodeReceived: (String) -> Unit,
    onCancel: () -> Unit
) {
    val palette = LocalLesonPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            private fun inspect(url: String?): Boolean {
                                if (url != null && url.startsWith(MicrosoftAuthClient.REDIRECT_URI)) {
                                    val code = Uri.parse(url).getQueryParameter("code")
                                    if (!code.isNullOrBlank()) {
                                        onCodeReceived(code)
                                    } else {
                                        onCancel()
                                    }
                                    return true
                                }
                                return false
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = inspect(request?.url?.toString())

                            @Deprecated("Deprecated in Java")
                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                                inspect(url)
                        }
                        loadUrl(MicrosoftAuthClient.buildAuthorizeUrl())
                    }
                },
                modifier = Modifier.fillMaxWidth().height(380.dp)
            )
        }
        NeonSecondaryButton(
            text = "Отмена",
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
