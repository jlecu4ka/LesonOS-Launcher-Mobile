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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.lesonos.launcher.data.model.BedrockGraphicsConfig
import com.lesonos.launcher.data.model.BedrockPackItem
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.data.model.LauncherSettings
import com.lesonos.launcher.engine.GameSurfaceActivity
import com.lesonos.launcher.engine.InstalledBedrockMod
import com.lesonos.launcher.ui.LauncherTab
import com.lesonos.launcher.ui.LauncherUiState
import com.lesonos.launcher.ui.LauncherViewModel
import com.lesonos.launcher.ui.components.AmbientNeonBackground
import com.lesonos.launcher.ui.components.AuthDialog
import com.lesonos.launcher.ui.components.BadgePill
import com.lesonos.launcher.ui.components.GooglePlayAuthDialog
import com.lesonos.launcher.ui.components.McVoxelTransitionOverlay
import com.lesonos.launcher.ui.components.StatusDot
import com.lesonos.launcher.ui.components.VoxelTransitionRequest
import com.lesonos.launcher.ui.components.VoxelWaveDirection
import com.lesonos.launcher.ui.screens.ConsoleScreen
import com.lesonos.launcher.ui.screens.ModsScreen
import com.lesonos.launcher.ui.screens.NewsScreen
import com.lesonos.launcher.ui.screens.PlayScreen
import com.lesonos.launcher.ui.screens.ProfileScreen
import com.lesonos.launcher.ui.screens.ServersScreen
import com.lesonos.launcher.ui.screens.SettingsScreen
import com.lesonos.launcher.ui.theme.LesonOSTheme
import com.lesonos.launcher.ui.theme.LocalLesonPalette
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        // Auto-detect freshly installed Minecraft Bedrock & battery optimization state
        viewModel.refreshInstalledBedrockState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsState()

            val apkPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.importAndInstallLocalBedrockApk(uri)
            }

            val shaderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.importShaderPack(uri)
            }

            val modPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.importLocalMod(uri)
            }

            val bedrockPackPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.importBedrockPackOrShader(uri)
            }

            val mojangFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri: Uri? ->
                if (uri != null) {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
                    viewModel.onMojangFolderPicked(uri)
                }
            }

            LesonOSTheme {
                LesonLauncherRoot(
                    state = state,
                    onSelectTabImmediate = viewModel::selectTabImmediate,
                    onOpenAuth = viewModel::openAuthModal,
                    onCloseAuth = viewModel::closeAuthModal,
                    onLoginLeson = viewModel::loginLeson,
                    onMicrosoftCode = viewModel::completeMicrosoftOAuth,
                    onSelectAccount = viewModel::selectAccount,
                    onRemoveAccount = viewModel::removeAccount,
                    onOpenGooglePlayAuth = viewModel::openGooglePlayAuth,
                    onCloseGooglePlayAuth = viewModel::closeGooglePlayAuth,
                    onSubmitGooglePlayToken = viewModel::signInGooglePlay,
                    onLogoutGooglePlay = viewModel::logoutGooglePlay,
                    onDownloadFromGooglePlay = viewModel::downloadAndInstallFromGooglePlay,
                    onRequestIgnoreBattery = viewModel::requestIgnoreBatteryOptimizations,
                    onSelectServer = viewModel::selectServer,
                    onToggleMod = viewModel::toggleMod,
                    onDeleteMod = viewModel::deleteMod,
                    onImportLocalMod = { modPicker.launch(arrayOf("*/*")) },
                    onInstallGitHubMod = viewModel::installModFromGitHub,
                    onOpenAddonInBedrock = viewModel::openAddonInBedrock,
                    onDownloadLesonPack = viewModel::downloadAndInstallLesonPack,
                    onImportLesonPackToBedrock = viewModel::importLesonPackToBedrock,
                    onClearLesonPackCache = viewModel::clearLesonPackCache,
                    onImportBedrockPack = { bedrockPackPicker.launch(arrayOf("*/*")) },
                    onToggleBedrockPack = viewModel::toggleBedrockPack,
                    onMoveBedrockPack = viewModel::moveBedrockPack,
                    onDeleteBedrockPack = viewModel::deleteBedrockPack,
                    onSendPackToBedrock = viewModel::sendPackToBedrock,
                    onUpdateBedrockGraphics = viewModel::updateBedrockGraphics,
                    onLinkMojangFolder = { mojangFolderPicker.launch(null) },
                    onApplyPreGameConfig = viewModel::applyBedrockGraphicsAndPacksNow,
                    onRefreshDistro = {
                        viewModel.refreshDistribution(showFeedback = true)
                        viewModel.refreshBedrockEnvironment()
                    },
                    onRefreshBedrock = { viewModel.refreshBedrockEnvironment(showFeedback = true) },
                    onRefreshNews = { viewModel.refreshNews(showFeedback = true) },
                    onRefreshProfile = {
                        state.selectedAccount?.let { viewModel.refreshProfileExtras(it) }
                        viewModel.showToast("Профиль обновлён")
                    },
                    onPlayOrInstallBedrock = viewModel::launchOrInstallBedrock,
                    onDownloadSelectedBedrock = viewModel::downloadAndInstallSelectedBedrock,
                    onImportLocalApk = {
                        apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/zip", "*/*"))
                    },
                    onInstallCachedApk = viewModel::installApkWithPermissionCheck,
                    onClearBedrockCache = viewModel::clearBedrockApkCache,
                    onOpenInstallPermission = { viewModel.bedrockManager.openInstallPermissionSettings() },
                    onAddServerToBedrock = viewModel::addServerToBedrock,
                    onSelectBedrockVersion = viewModel::selectBedrockVersion,
                    onToggleAutoConnect = viewModel::setAutoConnectOnLaunch,
                    onUpdateSettings = viewModel::updateSettings,
                    onUnlockDevKey = viewModel::unlockDevJavaWithKey,
                    onLockDevMode = viewModel::lockDevJavaMode,
                    onLaunchDevJava = viewModel::launchExperimentalJavaGame,
                    onImportShaderPack = { shaderPicker.launch(arrayOf("application/zip", "*/*")) },
                    onDeleteShaderPack = viewModel::deleteShaderPack,
                    onClearJavaCache = viewModel::clearJavaCache,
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
    onSelectTabImmediate: (LauncherTab) -> Unit,
    onOpenAuth: () -> Unit,
    onCloseAuth: () -> Unit,
    onLoginLeson: (String, String, String) -> Unit,
    onMicrosoftCode: (String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onOpenGooglePlayAuth: () -> Unit,
    onCloseGooglePlayAuth: () -> Unit,
    onSubmitGooglePlayToken: (String, String) -> Unit,
    onLogoutGooglePlay: () -> Unit,
    onDownloadFromGooglePlay: () -> Unit,
    onRequestIgnoreBattery: () -> Unit,
    onSelectServer: (String) -> Unit,
    onToggleMod: (String, Boolean) -> Unit,
    onDeleteMod: (String) -> Unit,
    onImportLocalMod: () -> Unit,
    onInstallGitHubMod: (String, String) -> Unit,
    onOpenAddonInBedrock: (InstalledBedrockMod) -> Unit,
    onDownloadLesonPack: () -> Unit,
    onImportLesonPackToBedrock: () -> Unit,
    onClearLesonPackCache: () -> Unit,
    onImportBedrockPack: () -> Unit,
    onToggleBedrockPack: (String, Boolean) -> Unit,
    onMoveBedrockPack: (String, Int) -> Unit,
    onDeleteBedrockPack: (BedrockPackItem) -> Unit,
    onSendPackToBedrock: (BedrockPackItem) -> Unit,
    onUpdateBedrockGraphics: ((BedrockGraphicsConfig) -> BedrockGraphicsConfig) -> Unit,
    onLinkMojangFolder: () -> Unit,
    onApplyPreGameConfig: () -> Unit,
    onRefreshDistro: () -> Unit,
    onRefreshBedrock: () -> Unit,
    onRefreshNews: () -> Unit,
    onRefreshProfile: () -> Unit,
    onPlayOrInstallBedrock: () -> Unit,
    onDownloadSelectedBedrock: () -> Unit,
    onImportLocalApk: () -> Unit,
    onInstallCachedApk: (File) -> Unit,
    onClearBedrockCache: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onAddServerToBedrock: (DistroServer) -> Unit,
    onSelectBedrockVersion: (String) -> Unit,
    onToggleAutoConnect: (Boolean) -> Unit,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onUnlockDevKey: (String) -> Boolean,
    onLockDevMode: () -> Unit,
    onLaunchDevJava: () -> Unit,
    onImportShaderPack: () -> Unit,
    onDeleteShaderPack: (File) -> Unit,
    onClearJavaCache: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onTestTouchHud: () -> Unit
) {
    val palette = LocalLesonPalette.current
    val config = LocalConfiguration.current
    val useRail = config.screenWidthDp >= 720

    // Site-style Voxel-Dither Bitmap Wave Transition state
    var voxelTransition by remember { mutableStateOf<VoxelTransitionRequest?>(null) }

    fun navigateToTab(target: LauncherTab) {
        if (target == state.activeTab) return
        if (!state.settings.voxelTransitionsEnabled) {
            onSelectTabImmediate(target)
            return
        }
        if (voxelTransition != null) return // click lock while wave is playing
        val dir = if (target.ordinal >= state.activeTab.ordinal) {
            VoxelWaveDirection.RIGHT
        } else {
            VoxelWaveDirection.LEFT
        }
        voxelTransition = VoxelTransitionRequest(
            id = System.nanoTime(),
            direction = dir,
            onMidpoint = { onSelectTabImmediate(target) }
        )
    }

    AmbientNeonBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            TopBrandHeader(
                state = state,
                onOpenAuth = onOpenAuth
            )

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (useRail) {
                    SideNavRail(
                        activeTab = state.activeTab,
                        onSelectTab = ::navigateToTab
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.activeTab) {
                        LauncherTab.PLAY -> PlayScreen(
                            state = state,
                            onPlayOrInstallBedrock = onPlayOrInstallBedrock,
                            onDownloadSelectedBedrock = onDownloadSelectedBedrock,
                            onDownloadFromGooglePlay = onDownloadFromGooglePlay,
                            onOpenGooglePlayAuth = onOpenGooglePlayAuth,
                            onImportLocalApk = onImportLocalApk,
                            onAddServerToBedrock = { onAddServerToBedrock(state.activeServer) },
                            onSelectBedrockVersion = onSelectBedrockVersion,
                            onToggleAutoConnect = onToggleAutoConnect,
                            onRefreshBedrock = onRefreshBedrock,
                            onDownloadLesonPack = onDownloadLesonPack,
                            onOpenPacksAndShaders = { navigateToTab(LauncherTab.MODS) },
                            onOpenServers = { navigateToTab(LauncherTab.SERVERS) },
                            onOpenAllNews = { navigateToTab(LauncherTab.NEWS) },
                            onOpenUrl = onOpenUrl
                        )
                        LauncherTab.MODS -> ModsScreen(
                            state = state,
                            onDownloadLesonPack = onDownloadLesonPack,
                            onImportLesonPackToBedrock = onImportLesonPackToBedrock,
                            onClearLesonPackCache = onClearLesonPackCache,
                            onImportBedrockPack = onImportBedrockPack,
                            onToggleBedrockPack = onToggleBedrockPack,
                            onMoveBedrockPack = onMoveBedrockPack,
                            onDeleteBedrockPack = onDeleteBedrockPack,
                            onSendPackToBedrock = onSendPackToBedrock,
                            onUpdateBedrockGraphics = onUpdateBedrockGraphics,
                            onLinkMojangFolder = onLinkMojangFolder,
                            onApplyPreGameConfig = onApplyPreGameConfig,
                            onToggleMod = onToggleMod,
                            onDeleteMod = onDeleteMod,
                            onImportLocalMod = onImportLocalMod,
                            onInstallGitHubMod = onInstallGitHubMod,
                            onOpenAddonInBedrock = onOpenAddonInBedrock
                        )
                        LauncherTab.SERVERS -> ServersScreen(
                            state = state,
                            onSelectServer = { id ->
                                onSelectServer(id)
                                navigateToTab(LauncherTab.PLAY)
                            },
                            onAddServerToBedrock = onAddServerToBedrock,
                            onRefreshDistro = onRefreshDistro,
                            onCopyAddress = onCopyText
                        )
                        LauncherTab.PROFILE -> ProfileScreen(
                            state = state,
                            onOpenAuth = onOpenAuth,
                            onRefreshProfile = onRefreshProfile,
                            onOpenUrl = onOpenUrl
                        )
                        LauncherTab.NEWS -> NewsScreen(
                            state = state,
                            onRefreshNews = onRefreshNews,
                            onOpenUrl = onOpenUrl
                        )
                        LauncherTab.SETTINGS -> SettingsScreen(
                            state = state,
                            onUpdateSettings = onUpdateSettings,
                            onSelectBedrockVersion = onSelectBedrockVersion,
                            onDownloadSelectedBedrock = onDownloadSelectedBedrock,
                            onDownloadFromGooglePlay = onDownloadFromGooglePlay,
                            onOpenGooglePlayAuth = onOpenGooglePlayAuth,
                            onLogoutGooglePlay = onLogoutGooglePlay,
                            onRequestIgnoreBattery = onRequestIgnoreBattery,
                            onImportLocalApk = onImportLocalApk,
                            onInstallCachedApk = onInstallCachedApk,
                            onClearBedrockCache = onClearBedrockCache,
                            onOpenInstallPermission = onOpenInstallPermission,
                            onCheckUpdates = onCheckUpdates,
                            onUnlockDevKey = onUnlockDevKey,
                            onLockDevMode = onLockDevMode,
                            onLaunchDevJava = onLaunchDevJava,
                            onImportShaderPack = onImportShaderPack,
                            onDeleteShaderPack = onDeleteShaderPack,
                            onClearJavaCache = onClearJavaCache,
                            onTestTouchHud = onTestTouchHud,
                            onOpenUrl = onOpenUrl
                        )
                        LauncherTab.CONSOLE -> ConsoleScreen(onCopyLogs = onCopyText)
                    }
                }
            }

            if (!useRail) {
                BottomGlassNavBar(
                    activeTab = state.activeTab,
                    onSelectTab = ::navigateToTab
                )
            }
        }

        // Fullscreen Voxel-Dither Bitmap Transition Overlay (identical to leson-os.online)
        McVoxelTransitionOverlay(
            request = voxelTransition,
            onFinished = { voxelTransition = null }
        )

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

        // Google Play Installer Auth Modal
        if (state.googlePlayModalOpen) {
            GooglePlayAuthDialog(
                state = state,
                onDismiss = onCloseGooglePlayAuth,
                onSubmitToken = onSubmitGooglePlayToken,
                onLogoutPlay = onLogoutGooglePlay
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
    val isOnline = state.geyserStatus.online || state.serverStatus.online
    val curPlayers = if (state.geyserStatus.online) state.geyserStatus.playersOnline else state.serverStatus.players
    val maxPlayers = if (state.geyserStatus.online) state.geyserStatus.playersMax else state.serverStatus.max

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xDD08080B))
            .border(width = 0.5.dp, color = palette.border)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_lesonos_logo),
                contentDescription = "LesonOS",
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
            Text(
                text = "LESONOS",
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(palette.primary, palette.accent)),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.0.sp
                ),
                maxLines = 1,
                softWrap = false
            )
            BadgePill(text = "v${BuildConfig.VERSION_NAME}", color = palette.primary)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.glass)
                    .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                StatusDot(online = isOnline)
                Text(
                    text = if (isOnline) "$curPlayers/$maxPlayers" else "OFF",
                    color = palette.textDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.card)
                    .border(1.dp, palette.borderPrimary, RoundedCornerShape(11.dp))
                    .clickable(onClick = onOpenAuth)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                AsyncImage(
                    model = acc?.avatar ?: LesonApiClient.avatarUrl("Steve"),
                    contentDescription = acc?.displayName ?: "Войти",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(5.dp))
                )
                Text(
                    text = (acc?.displayName ?: "Войти").let { if (it.length > 10) it.take(9) + "…" else it },
                    color = palette.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun iconForTab(tab: LauncherTab): ImageVector = when (tab) {
    LauncherTab.PLAY -> Icons.Rounded.PlayArrow
    LauncherTab.SERVERS -> Icons.Rounded.Dns
    LauncherTab.MODS -> Icons.Rounded.Extension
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
                    .background(if (selected) palette.primary.copy(alpha = 0.16f) else Color.Transparent)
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
            text = "Bedrock + GeyserMC\nleson-os.online:19132",
            color = palette.textMute,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}
