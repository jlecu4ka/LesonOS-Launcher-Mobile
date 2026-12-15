package com.lesonos.launcher.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lesonos.launcher.data.api.LesonApiClient
import com.lesonos.launcher.data.auth.MicrosoftAuthClient
import com.lesonos.launcher.data.model.Account
import com.lesonos.launcher.data.model.ActivityStats
import com.lesonos.launcher.data.model.AppUpdateInfo
import com.lesonos.launcher.data.model.AuthResult
import com.lesonos.launcher.data.model.BedrockGraphicsConfig
import com.lesonos.launcher.data.model.BedrockPackItem
import com.lesonos.launcher.data.model.BedrockVersionEntry
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.data.model.GeyserBedrockStatus
import com.lesonos.launcher.data.model.GooglePlayAccount
import com.lesonos.launcher.data.model.InstalledBedrockInfo
import com.lesonos.launcher.data.model.LauncherSettings
import com.lesonos.launcher.data.model.LesonPackStatus
import com.lesonos.launcher.data.model.NewsItem
import com.lesonos.launcher.data.model.ServerStatus
import com.lesonos.launcher.data.model.SyncProgress
import com.lesonos.launcher.data.store.LauncherLogger
import com.lesonos.launcher.data.store.LauncherStorage
import com.lesonos.launcher.engine.BedrockKeepAliveService
import com.lesonos.launcher.engine.BedrockManager
import com.lesonos.launcher.engine.BedrockPackManager
import com.lesonos.launcher.engine.DetectedCoreEngine
import com.lesonos.launcher.engine.GameSyncEngine
import com.lesonos.launcher.engine.GooglePlayBedrockInstaller
import com.lesonos.launcher.engine.InstalledBedrockMod
import com.lesonos.launcher.engine.ModsManager
import com.lesonos.launcher.engine.RuntimeCoreBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class LauncherTab(val title: String) {
    PLAY("Играть"),
    SERVERS("Сервера"),
    MODS("Моды"),
    PROFILE("Профиль"),
    NEWS("Новости"),
    SETTINGS("Настройки"),
    CONSOLE("Консоль")
}

data class LauncherUiState(
    val activeTab: LauncherTab = LauncherTab.PLAY,
    val accounts: List<Account> = emptyList(),
    val selectedAccount: Account? = null,
    val googlePlayAccount: GooglePlayAccount? = null,
    val googlePlayModalOpen: Boolean = false,
    val googlePlayLoading: Boolean = false,
    val googlePlayError: String? = null,
    val playStoreLatestVersion: String = "",
    val batteryOptimizationIgnored: Boolean = true,
    val servers: List<DistroServer> = LesonApiClient.fallbackServers(),
    val distroVersion: String = "1.0.5",
    val serverStatus: ServerStatus = ServerStatus(),
    val geyserStatus: GeyserBedrockStatus = GeyserBedrockStatus(),
    val installedBedrock: InstalledBedrockInfo = InstalledBedrockInfo(),
    val bedrockVersions: List<BedrockVersionEntry> = emptyList(),
    val cachedBedrockApks: List<File> = emptyList(),
    val installedMods: List<InstalledBedrockMod> = emptyList(),
    val modsLoading: Boolean = false,
    val lesonPackStatus: LesonPackStatus = LesonPackStatus(),
    val bedrockPacks: List<BedrockPackItem> = emptyList(),
    val mojangFolderConnected: Boolean = false,
    val news: List<NewsItem> = emptyList(),
    val activityStats: ActivityStats = ActivityStats(),
    val skinBitmap: Bitmap? = null,
    val settings: LauncherSettings = LauncherSettings(),
    val totalDeviceRamMb: Int = 4096,
    val syncProgress: SyncProgress = SyncProgress(),
    val shaderPacks: List<File> = emptyList(),
    val detectedCores: List<DetectedCoreEngine> = emptyList(),
    val embeddedJreReady: Boolean = false,
    val deviceAbi: String = "arm64-v8a",
    val authModalOpen: Boolean = false,
    val authLoading: Boolean = false,
    val authError: String? = null,
    val twoFaRequired: Boolean = false,
    val twoFaMethod: String = "email",
    val twoFaEmailMasked: String? = null,
    val updateInfo: AppUpdateInfo? = null,
    val toastMessage: String? = null
) {
    val activeServer: DistroServer
        get() = servers.firstOrNull { it.id == settings.selectedServerId }
            ?: servers.firstOrNull { it.mainServer }
            ?: servers.first()

    val selectedBedrockEntry: BedrockVersionEntry?
        get() {
            val wanted = settings.selectedBedrockVersion
            if (wanted == "auto" || wanted.isBlank()) {
                return bedrockVersions.firstOrNull { it.recommended } ?: bedrockVersions.firstOrNull()
            }
            return bedrockVersions.firstOrNull { it.version == wanted }
                ?: bedrockVersions.firstOrNull { it.recommended }
                ?: bedrockVersions.firstOrNull()
        }

    val isBedrockCompatible: Boolean
        get() {
            if (!installedBedrock.installed) return false
            if (installedBedrock.versionName.isBlank()) return true
            return BedrockManager.areVersionsCompatible(
                installedVersion = installedBedrock.versionName,
                targetVersion = geyserStatus.version,
                protocolName = geyserStatus.protocolName
            )
        }
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LauncherStorage(application)
    private val api = LesonApiClient()
    private val msAuth = MicrosoftAuthClient(api.httpClient)
    val bedrockManager = BedrockManager(application, api.httpClient)
    val packManager = BedrockPackManager(application, api.httpClient)
    val googlePlayInstaller = GooglePlayBedrockInstaller(application, api.httpClient)
    val modsManager = ModsManager(application, api.httpClient)
    private val syncEngine = GameSyncEngine(application, api.httpClient)
    val coreBridge = RuntimeCoreBridge(application)

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    init {
        bootstrap()
    }

    private fun bootstrap() {
        val accounts = storage.loadAccounts()
        val selectedUuid = storage.getSelectedAccountUuid()
        val selected = accounts.firstOrNull { it.uuid.equals(selectedUuid, ignoreCase = true) }
            ?: accounts.firstOrNull()
        val playAccount = storage.loadGooglePlayAccount()
        val settings = storage.loadSettings()
        val scannedPacks = packManager.scanLibraryPacks(settings.bedrockPacks)
        val mergedSettings = if (scannedPacks != settings.bedrockPacks) {
            settings.copy(bedrockPacks = scannedPacks).also { storage.saveSettings(it) }
        } else settings

        _uiState.update {
            it.copy(
                accounts = accounts,
                selectedAccount = selected,
                googlePlayAccount = playAccount,
                batteryOptimizationIgnored = bedrockManager.isBatteryOptimizationIgnored(),
                settings = mergedSettings,
                totalDeviceRamMb = storage.totalDeviceRamMb,
                installedBedrock = bedrockManager.getInstalledBedrock(),
                cachedBedrockApks = bedrockManager.listCachedApks(),
                installedMods = modsManager.listMods(),
                bedrockPacks = scannedPacks,
                mojangFolderConnected = packManager.hasMojangFolderAccess(mergedSettings.mojangFolderUri),
                detectedCores = coreBridge.detectCores(),
                embeddedJreReady = coreBridge.hasEmbeddedJre25(),
                deviceAbi = coreBridge.devicePrimaryAbi(),
                shaderPacks = syncEngine.listShaderPacks(mergedSettings.selectedServerId)
            )
        }

        refreshDistribution()
        refreshBedrockEnvironment()
        refreshLesonPackStatus()
        refreshNews()
        refreshServerStatus()
        selected?.let { refreshProfileExtras(it) }
        playAccount?.let { refreshPlayStoreVersion(it) }

        viewModelScope.launch {
            var tick = 0
            while (true) {
                delay(30_000L)
                tick++
                refreshServerStatus()
                if (tick % 2 == 0) {
                    refreshBedrockEnvironment()
                }
            }
        }
    }

    fun selectTabImmediate(tab: LauncherTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == LauncherTab.PROFILE) {
            _uiState.value.selectedAccount?.let { refreshProfileExtras(it) }
        } else if (tab == LauncherTab.PLAY || tab == LauncherTab.SETTINGS) {
            refreshInstalledBedrockState()
        }
    }

    fun refreshInstalledBedrockState() {
        val srvId = _uiState.value.activeServer.id
        _uiState.update {
            it.copy(
                installedBedrock = bedrockManager.getInstalledBedrock(),
                batteryOptimizationIgnored = bedrockManager.isBatteryOptimizationIgnored(),
                cachedBedrockApks = bedrockManager.listCachedApks(),
                installedMods = modsManager.listMods(),
                detectedCores = coreBridge.detectCores(),
                embeddedJreReady = coreBridge.hasEmbeddedJre25(),
                shaderPacks = syncEngine.listShaderPacks(srvId)
            )
        }
    }

    fun refreshBedrockEnvironment(showFeedback: Boolean = false) {
        viewModelScope.launch {
            val srv = _uiState.value.activeServer
            val geyser = bedrockManager.queryLiveGeyser(srv.address, srv.bedrockPort)
            val catalog = bedrockManager.fetchBedrockCatalog(_uiState.value.settings.bedrockCatalogUrl, geyser)
            val installed = bedrockManager.getInstalledBedrock()
            _uiState.update {
                it.copy(
                    geyserStatus = geyser,
                    bedrockVersions = catalog,
                    installedBedrock = installed,
                    cachedBedrockApks = bedrockManager.listCachedApks()
                )
            }
            if (showFeedback) {
                showToast("Geyser: Bedrock ${geyser.version} (${geyser.transport})")
            }
        }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
        viewModelScope.launch {
            delay(3400L)
            _uiState.update { if (it.toastMessage == msg) it.copy(toastMessage = null) else it }
        }
    }

    // === GOOGLE PLAY INSTALLER AUTH & DOWNLOAD (LeviLauncher v1.7.0+ style) ===
    fun openGooglePlayAuth() {
        _uiState.update { it.copy(googlePlayModalOpen = true, googlePlayError = null) }
    }

    fun closeGooglePlayAuth() {
        _uiState.update { it.copy(googlePlayModalOpen = false, googlePlayError = null, googlePlayLoading = false) }
    }

    fun signInGooglePlay(email: String, oauthOrAasToken: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(googlePlayLoading = true, googlePlayError = null) }
            val res = googlePlayInstaller.exchangeOAuthTokenForAas(email, oauthOrAasToken)
            res.onSuccess { acc ->
                storage.saveGooglePlayAccount(acc)
                _uiState.update {
                    it.copy(
                        googlePlayAccount = acc,
                        googlePlayLoading = false,
                        googlePlayModalOpen = false,
                        googlePlayError = null
                    )
                }
                showToast("Google Play подключён: ${acc.email}")
                refreshPlayStoreVersion(acc)
            }.onFailure { err ->
                val msg = err.message ?: "Не удалось войти в Google Play"
                LauncherLogger.error("GooglePlay", msg)
                _uiState.update { it.copy(googlePlayLoading = false, googlePlayError = msg) }
            }
        }
    }

    fun logoutGooglePlay() {
        storage.saveGooglePlayAccount(null)
        _uiState.update {
            it.copy(
                googlePlayAccount = null,
                playStoreLatestVersion = "",
                googlePlayError = null
            )
        }
        LauncherLogger.info("GooglePlay", "Выход из аккаунта Google Play выполнен.")
        showToast("Аккаунт Google Play отключён")
    }

    private fun refreshPlayStoreVersion(account: GooglePlayAccount) {
        viewModelScope.launch {
            googlePlayInstaller.fetchPlayMinecraftInfo(account).onSuccess { info ->
                _uiState.update { it.copy(playStoreLatestVersion = info.versionName) }
            }
        }
    }

    fun downloadAndInstallFromGooglePlay() {
        val state = _uiState.value
        if (state.syncProgress.active) return

        val playAcc = state.googlePlayAccount
        if (playAcc == null) {
            openGooglePlayAuth()
            showToast("Войдите в Google-аккаунт с лицензией Minecraft")
            return
        }

        if (!bedrockManager.canRequestPackageInstalls()) {
            showToast("Разрешите установку APK для LesonOS Launcher")
            bedrockManager.openInstallPermissionSettings()
            return
        }

        val targetCode = state.selectedBedrockEntry?.versionCode?.toInt() ?: 0

        viewModelScope.launch {
            try {
                val dl = googlePlayInstaller.downloadMinecraftFromPlay(
                    account = playAcc,
                    requestedVersionCode = targetCode,
                    onProgress = { p -> _uiState.update { it.copy(syncProgress = p) } }
                )
                val ok = googlePlayInstaller.installSplitApks(
                    apkFiles = dl.apkFiles,
                    onProgress = { p -> _uiState.update { it.copy(syncProgress = p) } }
                )
                if (ok) {
                    showToast("Подтвердите установку Bedrock ${dl.versionName} в окне Android")
                } else {
                    showToast("Не удалось запустить установку Split-APK")
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Ошибка загрузки из Google Play"
                LauncherLogger.error("GooglePlay", msg)
                _uiState.update { it.copy(syncProgress = SyncProgress(false)) }
                showToast(msg)
            }
        }
    }

    fun requestIgnoreBatteryOptimizations() {
        bedrockManager.requestIgnoreBatteryOptimizations()
        showToast("Отключите ограничения батареи для стабильного подключения")
    }


    // === BEDROCK MODS & ADDONS MANAGER (LeviLauncher-Android style) ===
    fun refreshModsList() {
        _uiState.update { it.copy(installedMods = modsManager.listMods()) }
    }

    fun toggleMod(modId: String, enabled: Boolean) {
        val next = modsManager.toggleMod(modId, enabled)
        _uiState.update { it.copy(installedMods = next) }
    }

    fun deleteMod(modId: String) {
        val next = modsManager.deleteMod(modId)
        _uiState.update { it.copy(installedMods = next) }
        showToast("Мод удалён")
    }

    fun importLocalMod(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(modsLoading = true) }
            val mod = modsManager.importLocalMod(uri)
            _uiState.update {
                it.copy(modsLoading = false, installedMods = modsManager.listMods())
            }
            if (mod != null) showToast("Добавлен мод: ${mod.name}")
            else showToast("Не удалось импортировать файл мода")
        }
    }

    fun installModFromGitHub(repo: String, name: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(modsLoading = true) }
            val res = modsManager.installFromGitHub(repo, name)
            _uiState.update {
                it.copy(modsLoading = false, installedMods = modsManager.listMods())
            }
            res.onSuccess { mod -> showToast("Установлен мод ${mod.name} ${mod.version}") }
                .onFailure { err -> showToast(err.message ?: "Ошибка установки мода") }
        }
    }

    fun openAddonInBedrock(mod: InstalledBedrockMod) {
        val ok = modsManager.openAddonInBedrock(mod)
        if (ok) showToast("Импорт ${mod.fileName} открыт в Minecraft Bedrock")
        else showToast("Установите Minecraft Bedrock для импорта аддонов")
    }

    // === LESONPACK + BEDROCK RESOURCE PACKS & SHADERS (PRE-GAME) ===
    fun refreshLesonPackStatus() {
        viewModelScope.launch {
            val st = packManager.checkLesonPackStatus()
            val curPacks = packManager.scanLibraryPacks(_uiState.value.settings.bedrockPacks)
            val mojangOk = packManager.hasMojangFolderAccess(_uiState.value.settings.mojangFolderUri)
            _uiState.update {
                it.copy(
                    lesonPackStatus = st,
                    bedrockPacks = curPacks,
                    mojangFolderConnected = mojangOk
                )
            }
        }
    }

    fun downloadAndInstallLesonPack() {
        if (_uiState.value.syncProgress.active) return
        viewModelScope.launch {
            try {
                packManager.downloadAndBuildLesonPack { p ->
                    _uiState.update { it.copy(syncProgress = p) }
                }
                val updatedList = packManager.scanLibraryPacks(_uiState.value.settings.bedrockPacks)
                updateSettings { it.copy(bedrockPacks = updatedList) }
                val st = packManager.checkLesonPackStatus()
                val mojangOk = packManager.hasMojangFolderAccess(_uiState.value.settings.mojangFolderUri)
                _uiState.update {
                    it.copy(
                        lesonPackStatus = st,
                        bedrockPacks = updatedList,
                        mojangFolderConnected = mojangOk
                    )
                }

                // Best-effort pre-game activation if games/com.mojang is writable (never launches Bedrock automatically!)
                var appliedDirect = false
                if (mojangOk) {
                    val res = runCatching {
                        packManager.applyPreGameConfigToMojang(
                            _uiState.value.settings.mojangFolderUri,
                            _uiState.value.settings.bedrockGraphics,
                            updatedList
                        )
                    }.getOrNull()
                    appliedDirect = res?.applied == true
                }

                if (appliedDirect) {
                    showToast("LesonPack обновлён и применён в games/com.mojang!")
                } else {
                    showToast("LesonPack скачан! Нажмите «Импорт в Bedrock», когда будете готовы открыть игру.")
                }
            } catch (e: Exception) {
                LauncherLogger.error("LesonPack", "Ошибка загрузки LesonPack: ${e.message}")
                _uiState.update { it.copy(syncProgress = SyncProgress(false)) }
                showToast("Ошибка LesonPack: ${e.localizedMessage ?: e.message}")
            }
        }
    }

    fun importLesonPackToBedrock() {
        val st = _uiState.value.lesonPackStatus
        val file = if (st.localFilePath.isNotBlank()) File(st.localFilePath) else null
        if (file == null || !file.exists()) {
            showToast("Сначала скачайте LesonPack")
            return
        }
        val ok = packManager.sendMcpackToBedrock(file)
        if (ok) showToast("Открыт импорт LesonPack.mcpack в Minecraft Bedrock")
        else showToast("Установите Minecraft Bedrock для импорта .mcpack")
    }

    fun clearLesonPackCache() {
        packManager.clearLesonPackCache()
        val remaining = packManager.scanLibraryPacks(_uiState.value.settings.bedrockPacks)
        updateSettings { it.copy(bedrockPacks = remaining) }
        viewModelScope.launch {
            val st = packManager.checkLesonPackStatus()
            _uiState.update { it.copy(lesonPackStatus = st, bedrockPacks = remaining) }
        }
        showToast("Кэш LesonPack очищен. Старые копии внутри Bedrock можно удалить в Настройках → Хранилище.")
    }

    fun importBedrockPackOrShader(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(modsLoading = true) }
            val item = packManager.importPackFromUri(uri)
            val updatedList = packManager.scanLibraryPacks(_uiState.value.settings.bedrockPacks)
            updateSettings { it.copy(bedrockPacks = updatedList) }
            _uiState.update { it.copy(modsLoading = false, bedrockPacks = updatedList) }
            if (item != null) {
                showToast("Добавлен ${if (item.isShader) "шейдер" else "ресурспак"}: ${item.name}")
            } else {
                showToast("Не удалось прочитать файл пакета")
            }
        }
    }

    fun toggleBedrockPack(packId: String, enabled: Boolean) {
        val updated = _uiState.value.bedrockPacks.map {
            if (it.id == packId) it.copy(enabled = enabled) else it
        }
        updateSettings { it.copy(bedrockPacks = updated) }
        _uiState.update { it.copy(bedrockPacks = updated) }
    }

    fun moveBedrockPack(packId: String, delta: Int) {
        val list = _uiState.value.bedrockPacks.toMutableList()
        val idx = list.indexOfFirst { it.id == packId }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        updateSettings { it.copy(bedrockPacks = list) }
        _uiState.update { it.copy(bedrockPacks = list) }
    }

    fun deleteBedrockPack(pack: BedrockPackItem) {
        packManager.deletePack(pack)
        val remaining = _uiState.value.bedrockPacks.filterNot { it.filePath == pack.filePath }
        updateSettings { it.copy(bedrockPacks = remaining) }
        _uiState.update { it.copy(bedrockPacks = remaining) }
        refreshLesonPackStatus()
        showToast("Удалён пакет: ${pack.name}")
    }

    fun sendPackToBedrock(pack: BedrockPackItem) {
        val ok = packManager.sendMcpackToBedrock(File(pack.filePath))
        if (ok) showToast("Открыт импорт ${pack.name} в Minecraft Bedrock")
        else showToast("Установите Minecraft Bedrock для импорта .mcpack")
    }

    fun updateBedrockGraphics(transform: (BedrockGraphicsConfig) -> BedrockGraphicsConfig) {
        updateSettings { it.copy(bedrockGraphics = transform(it.bedrockGraphics)) }
    }

    fun onMojangFolderPicked(uri: Uri) {
        val uriStr = uri.toString()
        updateSettings { it.copy(mojangFolderUri = uriStr) }
        val ok = packManager.hasMojangFolderAccess(uriStr)
        _uiState.update { it.copy(mojangFolderConnected = ok) }
        if (ok) {
            LauncherLogger.success("BedrockCfg", "Подключена папка games/com.mojang")
            showToast("Папка games/com.mojang подключена!")
            applyBedrockGraphicsAndPacksNow()
        } else {
            showToast("Выбрана папка без прав записи. Выберите games/com.mojang")
        }
    }

    fun applyBedrockGraphicsAndPacksNow() {
        viewModelScope.launch {
            val state = _uiState.value
            val res = packManager.applyPreGameConfigToMojang(
                treeUriStr = state.settings.mojangFolderUri,
                graphics = state.settings.bedrockGraphics,
                packs = state.bedrockPacks
            )
            _uiState.update {
                it.copy(mojangFolderConnected = packManager.hasMojangFolderAccess(state.settings.mojangFolderUri))
            }
            showToast(res.message)
        }
    }

    fun openAuthModal() {
        _uiState.update {
            it.copy(
                authModalOpen = true,
                authError = null,
                twoFaRequired = false,
                twoFaEmailMasked = null
            )
        }
    }

    fun closeAuthModal() {
        _uiState.update { it.copy(authModalOpen = false, authError = null, twoFaRequired = false) }
    }

    fun loginLeson(username: String, password: String, code: String) {
        if (username.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(authError = "Введите никнейм и пароль") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            when (val res = api.loginLeson(username, password, code)) {
                is AuthResult.Success -> {
                    val (acc, list) = storage.upsertAccount(res.account)
                    _uiState.update {
                        it.copy(
                            accounts = list,
                            selectedAccount = acc,
                            authLoading = false,
                            authModalOpen = false,
                            twoFaRequired = false,
                            authError = null
                        )
                    }
                    showToast("Добро пожаловать, ${acc.displayName}!")
                    refreshProfileExtras(acc)
                }
                is AuthResult.Require2FA -> {
                    _uiState.update {
                        it.copy(
                            authLoading = false,
                            twoFaRequired = true,
                            twoFaMethod = res.method,
                            twoFaEmailMasked = res.emailMasked,
                            authError = res.message
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update { it.copy(authLoading = false, authError = res.message) }
                }
            }
        }
    }

    fun completeMicrosoftOAuth(code: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            when (val res = msAuth.exchangeAuthCode(code)) {
                is AuthResult.Success -> {
                    val (acc, list) = storage.upsertAccount(res.account)
                    _uiState.update {
                        it.copy(
                            accounts = list,
                            selectedAccount = acc,
                            authLoading = false,
                            authModalOpen = false,
                            authError = null
                        )
                    }
                    showToast("Microsoft вход: ${acc.displayName}")
                    refreshProfileExtras(acc)
                }
                is AuthResult.Error -> {
                    _uiState.update { it.copy(authLoading = false, authError = res.message) }
                }
                is AuthResult.Require2FA -> Unit
            }
        }
    }

    fun selectAccount(uuid: String) {
        val acc = _uiState.value.accounts.firstOrNull { it.uuid.equals(uuid, ignoreCase = true) } ?: return
        storage.setSelectedAccountUuid(acc.uuid)
        _uiState.update { it.copy(selectedAccount = acc, authModalOpen = false) }
        showToast("Активный аккаунт: ${acc.displayName}")
        refreshProfileExtras(acc)
    }

    fun removeAccount(uuid: String) {
        val (next, remaining) = storage.removeAccount(uuid)
        _uiState.update { it.copy(accounts = remaining, selectedAccount = next) }
        if (next != null) refreshProfileExtras(next)
        else _uiState.update { it.copy(skinBitmap = null, activityStats = ActivityStats()) }
    }

    fun selectServer(serverId: String) {
        val updated = _uiState.value.settings.copy(selectedServerId = serverId)
        storage.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        val srv = _uiState.value.activeServer
        LauncherLogger.info("Server", "Выбран Bedrock-маршрут: ${srv.name} (${srv.address}:${srv.bedrockPort})")
        showToast("Выбран сервер: ${srv.name}")
        refreshBedrockEnvironment()
    }

    fun selectBedrockVersion(version: String) {
        val updated = _uiState.value.settings.copy(selectedBedrockVersion = version)
        storage.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        LauncherLogger.info("Bedrock", "Выбрана целевая версия Bedrock: $version")
        showToast("Выбрана версия Bedrock $version")
    }

    fun setAutoConnectOnLaunch(enabled: Boolean) {
        updateSettings { it.copy(autoConnectOnLaunch = enabled) }
    }

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val next = transform(_uiState.value.settings)
        storage.saveSettings(next)
        _uiState.update { it.copy(settings = next) }
        if (!next.keepAliveForegroundService) {
            BedrockKeepAliveService.stop(getApplication())
        }
    }

    fun unlockDevJavaWithKey(keyInput: String): Boolean {
        val ok = BedrockManager.verifyDevKey(keyInput)
        if (ok) {
            updateSettings { it.copy(devJavaUnlocked = true) }
            LauncherLogger.success("DevMode", "Доступ разработчика разблокирован (экспериментальный Java-режим активен).")
            showToast("Режим разработчика активирован")
        } else {
            LauncherLogger.warn("DevMode", "Неверный ключ доступа разработчика.")
            showToast("Неверный ключ разработчика")
        }
        return ok
    }

    fun lockDevJavaMode() {
        updateSettings { it.copy(devJavaUnlocked = false) }
        LauncherLogger.info("DevMode", "Режим разработчика скрыт.")
        showToast("Экспериментальный Java-режим скрыт")
    }

    fun refreshDistribution(showFeedback: Boolean = false) {
        viewModelScope.launch {
            val distro = api.fetchDistribution()
            _uiState.update {
                it.copy(
                    servers = distro.servers,
                    distroVersion = distro.version
                )
            }
            if (showFeedback) showToast("Список серверов обновлён")
        }
    }

    fun refreshServerStatus() {
        viewModelScope.launch {
            val st = api.fetchServerStatus()
            _uiState.update { it.copy(serverStatus = st) }
        }
    }

    fun refreshNews(showFeedback: Boolean = false) {
        viewModelScope.launch {
            val list = api.fetchNews()
            _uiState.update { it.copy(news = list) }
            if (showFeedback) showToast("Новости обновлены (${list.size})")
        }
    }

    fun refreshProfileExtras(account: Account) {
        viewModelScope.launch {
            val stats = api.fetchActivityStats(account.username)
            _uiState.update { it.copy(activityStats = stats) }
        }
        viewModelScope.launch {
            val bmp = api.fetchSkinBitmap(account.username)
            _uiState.update { it.copy(skinBitmap = bmp) }
        }
    }

    // === PRIMARY BEDROCK LAUNCH / DOWNLOAD / INSTALL FLOW ===
    fun launchOrInstallBedrock() {
        val state = _uiState.value
        val installed = bedrockManager.getInstalledBedrock()
        _uiState.update { it.copy(installedBedrock = installed) }

        if (installed.installed) {
            // Silently apply pre-game graphics/shaders & global_resource_packs if games/com.mojang is linked
            if (state.mojangFolderConnected) {
                viewModelScope.launch {
                    packManager.applyPreGameConfigToMojang(
                        treeUriStr = state.settings.mojangFolderUri,
                        graphics = state.settings.bedrockGraphics,
                        packs = state.bedrockPacks
                    )
                }
            }
            val srv = state.activeServer
            val ok = bedrockManager.launchBedrock(
                serverHost = srv.address,
                serverPort = srv.bedrockPort,
                autoConnect = state.settings.autoConnectOnLaunch,
                keepAliveService = state.settings.keepAliveForegroundService
            )
            if (ok) {
                showToast(
                    if (state.settings.autoConnectOnLaunch)
                        "Запуск Bedrock → ${srv.address}:${srv.bedrockPort}"
                    else
                        "Запуск Minecraft Bedrock (${installed.versionName.ifBlank { "установлен" }})"
                )
            } else {
                showToast("Не удалось открыть Minecraft Bedrock")
            }
            return
        }

        // Not installed -> prefer Google Play downloader if signed in, otherwise APK download
        if (state.googlePlayAccount != null) {
            downloadAndInstallFromGooglePlay()
        } else {
            downloadAndInstallSelectedBedrock()
        }
    }

    fun downloadAndInstallSelectedBedrock() {
        val state = _uiState.value
        if (state.syncProgress.active) return

        val entry = state.selectedBedrockEntry
        val targetVersion = entry?.version ?: state.geyserStatus.version.ifBlank { BedrockManager.LATEST_STABLE_BEDROCK }

        // 1. Check if APK/APKS for this version is already downloaded locally
        val cached = bedrockManager.getCachedApkForVersion(targetVersion)
        if (cached != null) {
            installApkWithPermissionCheck(cached)
            return
        }

        // 2. Determine download URL (custom URL overrides catalog URL)
        val url = state.settings.customBedrockApkUrl.trim().ifBlank { entry?.downloadUrl.orEmpty() }
        if (url.isBlank()) {
            if (state.googlePlayAccount != null) {
                downloadAndInstallFromGooglePlay()
            } else {
                openGooglePlayAuth()
                showToast("Войдите в Google Play или укажите прямую ссылку на APK")
            }
            return
        }

        viewModelScope.launch {
            try {
                val apkFile = bedrockManager.downloadBedrockApk(
                    version = targetVersion,
                    downloadUrl = url,
                    onProgress = { progress ->
                        _uiState.update { it.copy(syncProgress = progress) }
                    }
                )
                _uiState.update { it.copy(cachedBedrockApks = bedrockManager.listCachedApks()) }
                installApkWithPermissionCheck(apkFile)
            } catch (e: Exception) {
                LauncherLogger.error("Bedrock", e.message ?: "Ошибка скачивания APK")
                _uiState.update { it.copy(syncProgress = SyncProgress(false)) }
                showToast(e.message ?: "Ошибка загрузки APK Bedrock")
            }
        }
    }

    fun importAndInstallLocalBedrockApk(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(syncProgress = SyncProgress(true, "import", "Копирование локального APK/APKS...", 50)) }
            val file = bedrockManager.importLocalApk(uri)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgress(false),
                    cachedBedrockApks = bedrockManager.listCachedApks()
                )
            }
            if (file != null) {
                installApkWithPermissionCheck(file)
            } else {
                showToast("Не удалось прочитать выбранный файл .apk / .apks")
            }
        }
    }

    fun installApkWithPermissionCheck(apkFile: File) {
        if (!bedrockManager.canRequestPackageInstalls()) {
            showToast("Разрешите установку APK для LesonOS Launcher в открывшемся окне")
            bedrockManager.openInstallPermissionSettings()
            return
        }
        val isSplitBundle = apkFile.name.endsWith(".apks", true) ||
            apkFile.name.endsWith(".xapk", true) ||
            apkFile.name.endsWith(".zip", true)
        if (isSplitBundle) {
            viewModelScope.launch {
                val ok = googlePlayInstaller.installApksArchive(apkFile) { p ->
                    _uiState.update { it.copy(syncProgress = p) }
                }
                if (ok) {
                    showToast("Подтвердите установку Split-APK в системном окне Android")
                } else {
                    showToast("Ошибка установки Split-APK архива")
                }
            }
            return
        }

        val ok = bedrockManager.promptInstallApk(apkFile)
        if (ok) {
            showToast("Подтвердите установку Bedrock — после этого нажмите «Играть»!")
        } else {
            showToast("Не удалось запустить установщик Android")
        }
    }

    fun addServerToBedrock(server: DistroServer = _uiState.value.activeServer) {
        val ok = bedrockManager.addServerToBedrock(server.name, server.address, server.bedrockPort)
        if (ok) {
            showToast("Сервер ${server.address}:${server.bedrockPort} добавлен в Bedrock")
        } else {
            showToast("Сначала установите Minecraft Bedrock Edition")
        }
    }

    fun clearBedrockApkCache() {
        val removed = bedrockManager.clearCachedApks()
        _uiState.update { it.copy(cachedBedrockApks = bedrockManager.listCachedApks()) }
        showToast("Удалено скачанных APK: $removed")
    }

    fun checkUpdates() {
        viewModelScope.launch {
            showToast("Проверка обновлений на GitHub...")
            val info = api.checkGitHubUpdate()
            _uiState.update { it.copy(updateInfo = info) }
            if (info == null) {
                showToast("Релизы GitHub пока не опубликованы или нет сети")
            } else if (info.hasUpdate) {
                showToast("Доступна новая версия ${info.latestTag}!")
            } else {
                showToast("Установлена последняя версия (${info.latestTag})")
            }
        }
    }

    // === HIDDEN DEVELOPER-ONLY JAVA EXPERIMENTS ===
    fun importShaderPack(uri: Uri) {
        viewModelScope.launch {
            val srvId = _uiState.value.activeServer.id
            val file = syncEngine.importShaderPack(srvId, uri)
            if (file != null) {
                val updated = _uiState.value.settings.copy(
                    irisShadersEnabled = true,
                    selectedShaderPack = file.name
                )
                storage.saveSettings(updated)
                _uiState.update {
                    it.copy(settings = updated, shaderPacks = syncEngine.listShaderPacks(srvId))
                }
                showToast("Шейдерпак добавлен: ${file.name}")
            }
        }
    }

    fun deleteShaderPack(file: File) {
        val srvId = _uiState.value.activeServer.id
        syncEngine.deleteShaderPack(file)
        val cur = _uiState.value.settings
        val next = if (cur.selectedShaderPack == file.name) cur.copy(selectedShaderPack = "") else cur
        storage.saveSettings(next)
        _uiState.update { it.copy(settings = next, shaderPacks = syncEngine.listShaderPacks(srvId)) }
    }

    fun clearJavaCache() {
        viewModelScope.launch {
            syncEngine.clearCache()
            showToast("Кэш Java-экспериментов очищен")
        }
    }

    fun launchExperimentalJavaGame() {
        val state = _uiState.value
        if (!state.settings.devJavaUnlocked) return
        val account = state.selectedAccount
        if (account == null) {
            openAuthModal()
            showToast("Войдите в аккаунт для запуска Java-эксперимента")
            return
        }
        if (state.syncProgress.active) return

        viewModelScope.launch {
            try {
                val server = state.activeServer
                val res = syncEngine.syncServerProfile(
                    server = server,
                    account = account,
                    settings = state.settings,
                    onProgress = { progress -> _uiState.update { it.copy(syncProgress = progress) } }
                )
                coreBridge.launchJavaSession(
                    server = server,
                    account = account,
                    settings = state.settings,
                    instanceDir = res.instanceDir
                )
            } catch (e: Exception) {
                LauncherLogger.error("DevJava", "Ошибка Java-эксперимента: ${e.message}")
                _uiState.update { it.copy(syncProgress = SyncProgress(false)) }
                showToast("Ошибка: ${e.localizedMessage ?: e.message}")
            }
        }
    }
}
