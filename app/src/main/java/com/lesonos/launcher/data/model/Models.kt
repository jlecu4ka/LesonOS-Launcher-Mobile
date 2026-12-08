package com.lesonos.launcher.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AccountType {
    @SerialName("lesonos")
    LESONOS,

    @SerialName("microsoft")
    MICROSOFT
}

@Serializable
data class Account(
    val type: AccountType = AccountType.LESONOS,
    val username: String,
    val displayName: String = username,
    val uuid: String,
    val accessToken: String = "offline",
    val rank: String = "default",
    val coins: Int = 0,
    val avatar: String = "https://leson-os.online/get_avatar.php?username=$username",
    val addedAt: Long = System.currentTimeMillis()
)

@Serializable
data class GooglePlayAccount(
    val email: String,
    val aasToken: String,
    val displayName: String = email,
    val addedAt: Long = System.currentTimeMillis()
)

sealed interface AuthResult {
    data class Success(val account: Account) : AuthResult
    data class Require2FA(
        val method: String,
        val emailMasked: String?,
        val message: String
    ) : AuthResult
    data class Error(val message: String) : AuthResult
}

@Serializable
data class DistributionRoot(
    val version: String = "1.0.5",
    val rss: String = "https://leson-os.online/launcher/rss.xml",
    val servers: List<DistroServer> = emptyList()
)

@Serializable
data class DistroServer(
    val id: String,
    val name: String,
    val description: String = "",
    val icon: String = "",
    val version: String = "26.62",
    val address: String = "leson-os.online",
    val bedrockPort: Int = 19132,
    val minecraftVersion: String = "26.3",
    val mainServer: Boolean = false,
    val autoconnect: Boolean = false,
    val javaOptions: DistroJavaOptions = DistroJavaOptions(),
    val modules: List<DistroModule> = emptyList()
)

@Serializable
data class DistroJavaOptions(
    val supported: String = ">=25",
    val suggestedMajor: Int = 25,
    val ram: DistroRamOptions = DistroRamOptions()
)

@Serializable
data class DistroRamOptions(
    val recommended: Int = 4096,
    val minimum: Int = 2048
)

@Serializable
data class DistroModule(
    val id: String,
    val name: String = "",
    val type: String = "Library",
    val artifact: DistroArtifact = DistroArtifact(),
    val subModules: List<DistroModule> = emptyList()
)

@Serializable
data class DistroArtifact(
    val size: Long = 0L,
    @SerialName("MD5") val md5: String = "",
    val url: String = "",
    val path: String? = null
)

@Serializable
data class ServerStatus(
    val online: Boolean = false,
    val players: Int = 0,
    val max: Int = 120
)

@Serializable
data class GeyserBedrockStatus(
    val online: Boolean = false,
    val version: String = "26.62",
    val protocolName: String = "1.26.62",
    val protocolVersion: Int = 0,
    val transport: String = "NetherNet",
    val playersOnline: Int = 0,
    val playersMax: Int = 120,
    val pingMs: Int = -1,
    val motd: String = "LESONOS-MC"
)

@Serializable
data class BedrockVersionEntry(
    val version: String,
    val label: String,
    val notes: String = "",
    val recommended: Boolean = false,
    val downloadUrl: String = "",
    val versionCode: Long = 0L,
    val channel: String = "release",
    val transport: String = "NetherNet",
    val playDownloadSupported: Boolean = true,
    val fallbackStoreUrl: String = "https://play.google.com/store/apps/details?id=com.mojang.minecraftpe"
)

@Serializable
data class BedrockCatalogResponse(
    val latest: String = "",
    val versions: List<BedrockVersionEntry> = emptyList()
)

data class InstalledBedrockInfo(
    val installed: Boolean = false,
    val versionName: String = "",
    val versionCode: Long = 0L
)

data class LesonPackStatus(
    val downloaded: Boolean = false,
    val upToDate: Boolean = false,
    val localSha1: String = "",
    val remoteSha1: String = "",
    val sizeBytes: Long = 0L,
    val localFilePath: String = ""
)

@Serializable
data class BedrockPackItem(
    val id: String,
    val name: String,
    val description: String = "",
    val filePath: String,
    val fileName: String,
    val version: List<Int> = listOf(1, 0, 0),
    val isShader: Boolean = false,
    val isLesonPack: Boolean = false,
    val enabled: Boolean = true,
    val sizeBytes: Long = 0L
)

@Serializable
data class BedrockGraphicsConfig(
    /** 0 = Simple (максимум FPS), 1 = Fancy, 2 = Vibrant Visuals / Deferred Shaders (PBR) */
    val graphicsMode: Int = 1,
    val viewDistanceChunks: Int = 12,
    val maxFps: Int = 60,
    val fancyGraphics: Boolean = true,
    val smoothLighting: Boolean = true,
    val fancySkies: Boolean = true,
    val renderClouds: Boolean = true,
    val msaaLevel: Int = 2
)

@Serializable
data class NewsItem(
    val title: String,
    val tag: String = "Обновление",
    val date: String = "",
    val link: String = "https://leson-os.online",
    val body: String = ""
)

@Serializable
data class ActivityStats(
    val points: Int = 0,
    val rankPos: Int? = null,
    val available: Boolean = false
)

enum class RendererBackend(
    val id: String,
    val title: String,
    val subtitle: String,
    val envLibrary: String
) {
    MOBILE_GLUES(
        id = "mobileglues",
        title = "MobileGlues (OpenGL 4.6 → GLES 3.2)",
        subtitle = "Рекомендуется для MC 26.3 + Sodium + Iris Shaders",
        envLibrary = "libmobileglues.so"
    ),
    VULKAN_TURNIP(
        id = "vulkan",
        title = "Vulkan / Turnip (Native Vulkan)",
        subtitle = "Максимальный FPS на Snapdragon Adreno и Vulkan 1.3 GPU",
        envLibrary = "libvulkan_freedreno.so"
    ),
    ZINK(
        id = "zink",
        title = "Mesa Zink (OpenGL → Vulkan)",
        subtitle = "Полноценный OpenGL поверх Vulkan с поддержкой шейдеров",
        envLibrary = "libOSMesa_zink.so"
    ),
    GL4ES(
        id = "gl4es",
        title = "NG-GL4ES (OpenGL 2.1 / 3.2)",
        subtitle = "Максимальная совместимость для старых GPU и Mali",
        envLibrary = "libgl4es_114.so"
    );

    companion object {
        fun fromId(id: String): RendererBackend = entries.firstOrNull { it.id == id } ?: MOBILE_GLUES
    }
}

enum class TouchLayoutPreset(val id: String, val title: String) {
    THUMBSTICK("thumbstick", "Джойстик + Сенсорные кнопки"),
    DPAD("dpad", "Классический D-Pad (как в Bedrock)"),
    TABLET("tablet", "Планшет / Геймпад (увеличенная сетка)");

    companion object {
        fun fromId(id: String): TouchLayoutPreset = entries.firstOrNull { it.id == id } ?: THUMBSTICK
    }
}

enum class LaunchEngineMode(val id: String, val title: String, val subtitle: String) {
    AUTO("auto", "Автовыбор (Рекомендуется)", "Использует установленный Zalith/Mojo/Pojav или встроенный движок"),
    EMBEDDED("embedded", "Встроенный движок LesonOS", "Запуск через встроенный HUD, профиль 26.3 и JRE 25 runtime"),
    ZALITH("zalith", "ZalithLauncher 2 Core", "Синхронизация 26.3 Fabric и запуск через ZalithLauncher 2"),
    MOJO("mojo", "MojoLauncher / MJLauncher Core", "Синхронизация 26.3 Fabric и запуск через MojoLauncher"),
    POJAV("pojav", "PojavLauncher Core", "Синхронизация 26.3 Fabric и запуск через PojavLauncher");

    companion object {
        fun fromId(id: String): LaunchEngineMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

@Serializable
data class LauncherSettings(
    // Bedrock-first primary settings
    val selectedServerId: String = "LesonOS-Main-RU",
    val selectedBedrockVersion: String = "auto",
    val autoConnectOnLaunch: Boolean = false, // OFF by default per user requirement!
    val keepAliveForegroundService: Boolean = true, // Keeps session alive on app switch (like LeviLauncher v1.7.2)
    val voxelTransitionsEnabled: Boolean = true,
    val customBedrockApkUrl: String = "",
    val bedrockCatalogUrl: String = "https://leson-os.online/launcher/bedrock.json",
    val mojangFolderUri: String = "",
    val bedrockGraphics: BedrockGraphicsConfig = BedrockGraphicsConfig(),
    val bedrockPacks: List<BedrockPackItem> = emptyList(),

    // Hidden Developer Mode (Java Experiments only when unlocked with Dev Key)
    val devJavaUnlocked: Boolean = false,
    val ramMaxMb: Int = 3072,
    val ramMinMb: Int = 1024,
    val rendererId: String = RendererBackend.MOBILE_GLUES.id,
    val launchEngineId: String = LaunchEngineMode.AUTO.id,
    val touchControlsEnabled: Boolean = true,
    val touchLayoutId: String = TouchLayoutPreset.THUMBSTICK.id,
    val touchOpacity: Float = 0.78f,
    val touchScale: Float = 1.0f,
    val touchSensitivity: Float = 1.0f,
    val irisShadersEnabled: Boolean = true,
    val selectedShaderPack: String = "",
    val autoConnect: Boolean = false,
    val autoAcceptResourcePack: Boolean = true,
    val renderScalePercent: Int = 85,
    val jvmExtraArgs: String = "-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions -XX:G1NewSizePercent=20 -XX:MaxGCPauseMillis=50"
)

enum class LogLevel { INFO, WARN, ERROR, SUCCESS }

data class LogEntry(
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

data class SyncProgress(
    val active: Boolean = false,
    val stage: String = "",
    val message: String = "",
    val percent: Int = 0
)

data class AppUpdateInfo(
    val latestTag: String,
    val downloadUrl: String,
    val releaseNotes: String,
    val hasUpdate: Boolean
)
