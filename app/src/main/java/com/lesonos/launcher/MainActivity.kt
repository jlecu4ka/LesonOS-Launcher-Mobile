package com.lesonos.launcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lesonos.launcher.data.api.LesonApiClient
import com.lesonos.launcher.engine.GameSurfaceActivity
import com.lesonos.launcher.ui.LauncherTab
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.LauncherViewModel
import com.lesonos.launcher.ui.components.AmbientNeonBackground
import com.lesonos.launcher.ui.components.AuthDialog
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.StatusDot
import com.lesonos.launcher.ui.screens.ConsoleScreen
import com.lesonos.launcher.ui.screens.NewsScreen
import com.lesonos.launcher.ui.screens.PlayScreen
import com.lesonos.launcher.ui.screens.ProfileScreen
import com.lesonos.launcher.ui.screens.ServersScreen
import com.lesonos.launcher.ui.screens.SettingsScreen
import com.lesonos.launcher.ui.theme.LesonOSTheme
import com.lesonos.launcher.ui.theme.LocalLesonPalette

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsState()
            val shaderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.importShaderPack(uri)
            }

            LesonOSTheme {
                LesonLauncherRoot(
                    state = state,
                    onSelectTab = viewModel::selectTab,
                    onOpenAuth = viewModel::openAuthModal,
                    onCloseAuth = viewModel::closeAuthModal,
                    onLoginLeson = viewModel::loginLeson,
                    onMicrosoftCode = viewModel::completeMicrosoftOAuth,
                    onSelectAccount = viewModel::selectAccount,
                    onRemoveAccount = viewModel::removeAccount,
                    onSelectServer = { id ->
                        viewModel.selectServer(id)
                        viewModel.selectTab(LauncherTab.PLAY)
                    },
                    onRefreshDistro = { viewModel.refreshDistribution(showFeedback = true) },
                    onRefreshNews = { viewModel.refreshNews(showFeedback = true) },
                    onRefreshProfile = {
                        state.selectedAccount?.let { viewModel.refreshProfileExtras(it) }
                        viewModel.showToast("Профиль обновлён")
                    },
                    onPlayJava = viewModel::launchJavaGame,
                    onPlayBedrock = viewModel::launchBedrockFallback,
                    onUpdateSettings = viewModel::updateSettings,
                    onImportShaderPack = { shaderPicker.launch(arrayOf("application/zip", "*/*")) },
                    onDeleteShaderPack = viewModel::deleteShaderPack,
                    onClearCache = viewModel::clearCache,
                    onCheckUpdates = viewModel::checkUpdates,
                    onOpenUrl = ::openExternalUrl,
                    onCopyText = { text ->
                        copyToClipboard(text)
                        viewModel.showToast("Скопировано в буфер обмена")
                    },
                    onTestTouchHud = { openTouchHudPreview(state) }
                )
            }
        }
    }

    private fun openExternalUrl(url: String) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("LesonOS", text))
    }

    private fun openTouchHudPreview(state: LauncherUiState) {
        val srv = state.activeServer
        val intent = Intent(this, GameSurfaceActivity::class.java).apply {
            putExtra(GameSurfaceActivity.EXTRA_SERVER_ID, srv.id)
            putExtra(GameSurfaceActivity.EXTRA_SERVER_NAME, srv.name)
            putExtra(GameSurfaceActivity.EXTRA_SERVER_ADDR, srv.address)
            putExtra(GameSurfaceActivity.EXTRA_MC_VERSION, srv.minecraftVersion)
            putExtra(GameSurfaceActivity.EXTRA_USERNAME, state.selectedAccount?.displayName ?: "Player")
            putExtra(GameSurfaceActivity.EXTRA_RENDERER, state.settings.rendererId.uppercase())
            putExtra(GameSurfaceActivity.EXTRA_RAM_MB, state.settings.ramMaxMb)
            putExtra(GameSurfaceActivity.EXTRA_TOUCH_LAYOUT, state.settings.touchLayoutId)
            putExtra(GameSurfaceActivity.EXTRA_TOUCH_OPACITY, state.settings.touchOpacity)
            putExtra(GameSurfaceActivity.EXTRA_TOUCH_SCALE, state.settings.touchScale)
        }
        startActivity(intent)
    }
}

@Composable
private fun LesonLauncherRoot(
    state: LauncherUiState,
    onSelectTab: (LauncherTab) -> Unit,
    onOpenAuth: () -> Unit,
    onCloseAuth: () -> Unit,
    onLoginLeson: (String, String, String) -> Unit,
    onMicrosoftCode: (String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onSelectServer: (String) -> Unit,
    onRefreshDistro: () -> Unit,
    onRefreshNews: () -> Unit,
    onRefreshProfile: () -> Unit,
    onPlayJava: () -> Unit,
    onPlayBedrock: () -> Unit,
    onUpdateSettings: ((com.lesonos.launcher.data.model.LauncherSettings) -> com.lesonos.launcher.data.model.LauncherSettings) -> Unit,
    onImportShaderPack: () -> Unit,
    onDeleteShaderPack: (java.io.File) -> Unit,
    onClearCache: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onTestTouchHud: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val config = LocalConfiguration.current
    val useRail = config.screenWidthDp >= 720

    AmbientNeonBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Neon Glass Header
            TopBrandHeader(
                state = state,
                onOpenAuth = onOpenAuth
            )

            // Main Adaptive Body (NavigationRail on tablet/Waydroid landscape, BottomBar on phone)
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (useRail) {
                    SideNavRail(
                        activeTab = state.activeTab,
                        onSelectTab = onSelectTab
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = state.activeTab,
                        transitionSpec = {
                            (fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 16 })
                                .togetherWith(fadeOut(tween(180)))
                        },
                        label = "tabTransition"
                    ) { tab ->
                        when (tab) {
                            LauncherTab.PLAY -> PlayScreen(
                                state = state,
                                onPlayJava = onPlayJava,
                                onPlayBedrock = onPlayBedrock,
                                onOpenServers = { onSelectTab(LauncherTab.SERVERS) },
                                onOpenAllNews = { onSelectTab(LauncherTab.NEWS) },
                                onOpenSettings = { onSelectTab(LauncherTab.SETTINGS) },
                                onOpenUrl = onOpenUrl
                            )
                            LauncherTab.SERVERS -> ServersScreen(
                                state = state,
                                onSelectServer = onSelectServer,
                                onRefreshDistro = onRefreshDistro,
                                onLaunchBedrock = onPlayBedrock,
                                onCopyAddress = onCopyText
                            )
                            LauncherTab.PROFILE -> ProfileScreen(
                                state = state,
                                onOpenAuth = onOpenAuth,
                                onRefreshProfile = onRefreshProfile,
                                onOpenUrl = onOpenUrl,
                                onImportShader = onImportShaderPack
                            )
                            LauncherTab.NEWS -> NewsScreen(
                                state = state,
                                onRefreshNews = onRefreshNews,
                                onOpenUrl = onOpenUrl
                            )
                            LauncherTab.SETTINGS -> SettingsScreen(
                                state = state,
                                onUpdateSettings = onUpdateSettings,
                                onImportShaderPack = onImportShaderPack,
                                onDeleteShaderPack = onDeleteShaderPack,
                                onClearCache = onClearCache,
                                onCheckUpdates = onCheckUpdates,
                                onOpenUrl = onOpenUrl,
                                onTestTouchHud = onTestTouchHud
                            )
                            LauncherTab.CONSOLE -> ConsoleScreen(onCopyLogs = onCopyText)
                        }
                    }
                }
            }

            if (!useRail) {
                BottomGlassNavBar(
                    activeTab = state.activeTab,
                    onSelectTab = onSelectTab
                )
            }
        }

        // Toast Notification Overlay
        AnimatedVisibility(
            visible = !state.toastMessage.isNullOrBlank(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (useRail) 20.dp else 76.dp, start = 20.dp, end = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xF514141A))
                    .border(1.dp, palette.borderPrimary, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Text(
                    text = state.toastMessage.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Auth Modal
        if (state.authModalOpen) {
            AuthDialog(
                state = state,
                onDismiss = onCloseAuth,
                onLoginLeson = onLoginLeson,
                onMicrosoftAuthCode = onMicrosoftCode,
                onSelectAccount = onSelectAccount,
                onRemoveAccount = onRemoveAccount,
                onOpenRegister = { onOpenUrl("https://leson-os.online") }
            )
        }
    }
}

@Composable
private fun TopBrandHeader(
    state: LauncherUiState,
    onOpenAuth: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val acc = state.selectedAccount

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xDD08080B))
            .border(width = 0.5.dp, color = palette.border)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_lesonos_logo),
                contentDescription = "LesonOS",
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Text(
                text = "LESONOS-MC",
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(palette.primary, palette.accent)),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.3.sp
                )
            )
            BadgePill(text = "v${BuildConfig.VERSION_NAME}", color = palette.primary)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Online status pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.glass)
                    .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusDot(online = state.serverStatus.online)
                Text(
                    text = if (state.serverStatus.online) "${state.serverStatus.players}/${state.serverStatus.max}" else "OFF",
                    color = palette.textDim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Account pill button
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.card)
                    .border(1.dp, palette.borderPrimary, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenAuth)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AsyncImage(
                    model = acc?.avatar ?: LesonApiClient.avatarUrl("Steve"),
                    contentDescription = acc?.displayName ?: "Войти",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Text(
                    text = acc?.displayName ?: "Войти",
                    color = palette.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun iconForTab(tab: LauncherTab): ImageVector = when (tab) {
    LauncherTab.PLAY -> Icons.Rounded.PlayArrow
    LauncherTab.SERVERS -> Icons.Rounded.Dns
    LauncherTab.PROFILE -> Icons.Rounded.Person
    LauncherTab.NEWS -> Icons.Rounded.Newspaper
    LauncherTab.SETTINGS -> Icons.Rounded.Settings
    LauncherTab.CONSOLE -> Icons.Rounded.Terminal
}

@Composable
private fun BottomGlassNavBar(
    activeTab: LauncherTab,
    onSelectTab: (LauncherTab) -> Unit
) {
    val palette = LocalLesonPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xEB0B0B0F))
            .border(0.5.dp, palette.border)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LauncherTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val shape = RoundedCornerShape(12.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(
                        if (selected) palette.primary.copy(alpha = 0.16f) else Color.Transparent
                    )
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) palette.borderPrimary else Color.Transparent,
                        shape = shape
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = iconForTab(tab),
                    contentDescription = tab.title,
                    tint = if (selected) palette.primary else palette.textDim,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = tab.title,
                    color = if (selected) Color.White else palette.textDim,
                    fontSize = 9.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SideNavRail(
    activeTab: LauncherTab,
    onSelectTab: (LauncherTab) -> Unit
) {
    val palette = LocalLesonPalette.current
    Column(
        modifier = Modifier
            .width(190.dp)
            .fillMaxHeight()
            .background(Color(0xD90B0B0E))
            .border(0.5.dp, palette.border)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LauncherTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(
                        if (selected) Brush.horizontalGradient(
                            listOf(palette.primary.copy(alpha = 0.22f), palette.accent.copy(alpha = 0.08f))
                        ) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                    )
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) palette.borderPrimary else Color.Transparent,
                        shape = shape
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = iconForTab(tab),
                    contentDescription = tab.title,
                    tint = if (selected) palette.primary else palette.textDim,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = tab.title,
                    color = if (selected) Color.White else palette.textDim,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "MC 26.3 Fabric\nleson-os.online",
            color = palette.textMute,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}
