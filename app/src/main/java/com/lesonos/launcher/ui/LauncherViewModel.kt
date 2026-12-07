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
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.data.model.LauncherSettings
import com.lesonos.launcher.data.model.NewsItem
import com.lesonos.launcher.data.model.ServerStatus
import com.lesonos.launcher.data.model.SyncProgress
import com.lesonos.launcher.data.store.LauncherLogger
import com.lesonos.launcher.data.store.LauncherStorage
import com.lesonos.launcher.engine.DetectedCoreEngine
import com.lesonos.launcher.engine.GameSyncEngine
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
    PROFILE("Профиль"),
    NEWS("Новости"),
    SETTINGS("Настройки"),
    CONSOLE("Консоль")
}

data class LauncherUiState(
    val activeTab: LauncherTab = LauncherTab.PLAY,
    val accounts: List<Account> = emptyList(),
    val selectedAccount: Account? = null,
    val servers: List<DistroServer> = LesonApiClient.fallbackServers(),
    val distroVersion: String = "1.0.5",
    val serverStatus: ServerStatus = ServerStatus(),
    val news: List<NewsItem> = emptyList(),
    val activityStats: ActivityStats = ActivityStats(),
    val skinBitmap: Bitmap? = null,
    val settings: LauncherSettings = LauncherSettings(),
    val totalDeviceRamMb: Int = 4096,
    val syncProgress: SyncProgress = SyncProgress(),
    val shaderPacks: List<File> = emptyList(),
    val detectedCores: List<DetectedCoreEngine> = emptyList(),
    val bedrockInstalled: Boolean = false,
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
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LauncherStorage(application)
    private val api = LesonApiClient()
    private val msAuth = MicrosoftAuthClient(api.httpClient)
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
        val settings = storage.loadSettings()

        _uiState.update {
            it.copy(
                accounts = accounts,
                selectedAccount = selected,
                settings = settings,
                totalDeviceRamMb = storage.totalDeviceRamMb,
                detectedCores = coreBridge.detectCores(),
                bedrockInstalled = coreBridge.isBedrockInstalled(),
                embeddedJreReady = coreBridge.hasEmbeddedJre25(),
                deviceAbi = coreBridge.devicePrimaryAbi(),
                shaderPacks = syncEngine.listShaderPacks(settings.selectedServerId)
            )
        }

        refreshDistribution()
        refreshNews()
        refreshServerStatus()
        selected?.let { refreshProfileExtras(it) }

        // Periodic status polling every 30s
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                refreshServerStatus()
            }
        }
    }

    fun selectTab(tab: LauncherTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == LauncherTab.PROFILE) {
            _uiState.value.selectedAccount?.let { refreshProfileExtras(it) }
        } else if (tab == LauncherTab.SETTINGS) {
            refreshEnvironmentState()
        }
    }

    fun refreshEnvironmentState() {
        val srvId = _uiState.value.activeServer.id
        _uiState.update {
            it.copy(
                detectedCores = coreBridge.detectCores(),
                bedrockInstalled = coreBridge.isBedrockInstalled(),
                embeddedJreReady = coreBridge.hasEmbeddedJre25(),
                shaderPacks = syncEngine.listShaderPacks(srvId)
            )
        }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
        viewModelScope.launch {
            delay(3400L)
            _uiState.update { if (it.toastMessage == msg) it.copy(toastMessage = null) else it }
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
        _uiState.update {
            it.copy(
                settings = updated,
                shaderPacks = syncEngine.listShaderPacks(serverId)
            )
        }
        val srv = _uiState.value.activeServer
        LauncherLogger.info("Server", "Выбран маршрут: ${srv.name} (${srv.address})")
        showToast("Выбран сервер: ${srv.name}")
    }

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val next = transform(_uiState.value.settings)
        storage.saveSettings(next)
        _uiState.update { it.copy(settings = next) }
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
            if (showFeedback) showToast("Список серверов обновлён (v${distro.version})")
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
                    it.copy(
                        settings = updated,
                        shaderPacks = syncEngine.listShaderPacks(srvId)
                    )
                }
                showToast("Шейдерпак добавлен: ${file.name}")
            } else {
                showToast("Не удалось импортировать файл шейдера")
            }
        }
    }

    fun deleteShaderPack(file: File) {
        val srvId = _uiState.value.activeServer.id
        syncEngine.deleteShaderPack(file)
        val cur = _uiState.value.settings
        val next = if (cur.selectedShaderPack == file.name) cur.copy(selectedShaderPack = "") else cur
        storage.saveSettings(next)
        _uiState.update {
            it.copy(settings = next, shaderPacks = syncEngine.listShaderPacks(srvId))
        }
        showToast("Шейдерпак удалён")
    }

    fun clearCache() {
        viewModelScope.launch {
            syncEngine.clearCache()
            showToast("Кэш версий и библиотек очищен")
        }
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

    fun launchBedrockFallback() {
        val ok = coreBridge.launchBedrockFallback()
        if (!ok) {
            showToast("Minecraft Bedrock не найден. Адрес: leson-os.online:19132")
        }
    }

    fun launchJavaGame() {
        val state = _uiState.value
        val account = state.selectedAccount
        if (account == null) {
            openAuthModal()
            showToast("Сначала войдите в аккаунт LesonOS или Microsoft")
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
                    onProgress = { progress ->
                        _uiState.update { it.copy(syncProgress = progress) }
                    }
                )
                val outcome = coreBridge.launchJavaSession(
                    server = server,
                    account = account,
                    settings = state.settings,
                    instanceDir = res.instanceDir
                )
                when (outcome) {
                    is RuntimeCoreBridge.LaunchOutcome.LaunchedExternalCore ->
                        showToast("Запуск через ${outcome.coreName} (${res.modsCount} модов MC 26.3)")
                    RuntimeCoreBridge.LaunchOutcome.LaunchedEmbeddedSurface ->
                        showToast("Профиль MC 26.3 синхронизирован (${res.modsCount} модов)")
                }
            } catch (e: Exception) {
                LauncherLogger.error("Launch", "Ошибка подготовки запуска: ${e.message}")
                _uiState.update { it.copy(syncProgress = SyncProgress(false, "error", "", 0)) }
                showToast("Ошибка: ${e.localizedMessage ?: e.message}")
            }
        }
    }
}
