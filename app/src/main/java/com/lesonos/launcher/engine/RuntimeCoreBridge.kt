package com.lesonos.launcher.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.lesonos.launcher.data.model.Account
import com.lesonos.launcher.data.model.DistroServer
import com.lesonos.launcher.data.model.LaunchEngineMode
import com.lesonos.launcher.data.model.LauncherSettings
import com.lesonos.launcher.data.model.RendererBackend
import com.lesonos.launcher.data.store.LauncherLogger
import java.io.File

data class DetectedCoreEngine(
    val mode: LaunchEngineMode,
    val packageName: String,
    val label: String,
    val installed: Boolean,
    val downloadUrl: String
)

class RuntimeCoreBridge(private val context: Context) {

    companion object {
        const val PKG_ZALITH = "com.movtery.zalithlauncher"
        const val PKG_MOJO = "git.artdeell.mojo"
        const val PKG_POJAV = "net.kdt.pojavlaunch"
        const val PKG_BEDROCK = "com.mojang.minecraftpe"

        const val URL_ZALITH_RELEASES = "https://github.com/ZalithLauncher/ZalithLauncher2/releases/latest"
        const val URL_MOJO_RELEASES = "https://github.com/MojoLauncher/MojoLauncher/releases/latest"
        const val URL_POJAV_RELEASES = "https://github.com/PojavLauncherTeam/PojavLauncher/releases/latest"
        const val BEDROCK_HOST = "leson-os.online"
        const val BEDROCK_PORT = 19132
    }

    fun isPackageInstalled(pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun detectCores(): List<DetectedCoreEngine> = listOf(
        DetectedCoreEngine(
            mode = LaunchEngineMode.ZALITH,
            packageName = PKG_ZALITH,
            label = "ZalithLauncher 2 (Pojav Core + JRE 25)",
            installed = isPackageInstalled(PKG_ZALITH),
            downloadUrl = URL_ZALITH_RELEASES
        ),
        DetectedCoreEngine(
            mode = LaunchEngineMode.MOJO,
            packageName = PKG_MOJO,
            label = "MojoLauncher / MJLauncher (MC 26.3 Ready)",
            installed = isPackageInstalled(PKG_MOJO),
            downloadUrl = URL_MOJO_RELEASES
        ),
        DetectedCoreEngine(
            mode = LaunchEngineMode.POJAV,
            packageName = PKG_POJAV,
            label = "PojavLauncher Core",
            installed = isPackageInstalled(PKG_POJAV),
            downloadUrl = URL_POJAV_RELEASES
        )
    )

    fun isBedrockInstalled(): Boolean = isPackageInstalled(PKG_BEDROCK)

    fun hasEmbeddedJre25(): Boolean {
        val jreBin = File(context.filesDir, "runtimes/jre-25/bin/java")
        return jreBin.exists() && jreBin.canExecute()
    }

    fun devicePrimaryAbi(): String = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

    fun launchBedrockFallback(): Boolean {
        val deepLink = Uri.parse("minecraft://?addExternalServer=LesonOS-MC|$BEDROCK_HOST:$BEDROCK_PORT")
        LauncherLogger.info("Bedrock", "Запуск Bedrock Edition → $BEDROCK_HOST:$BEDROCK_PORT")
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            LauncherLogger.warn("Bedrock", "Minecraft Bedrock не установлен на устройстве (${it.message})")
            false
        }
    }

    fun launchJavaSession(
        server: DistroServer,
        account: Account,
        settings: LauncherSettings,
        instanceDir: File
    ): LaunchOutcome {
        val requested = LaunchEngineMode.fromId(settings.launchEngineId)
        val cores = detectCores()
        val chosenExternal = when (requested) {
            LaunchEngineMode.ZALITH -> cores.firstOrNull { it.mode == LaunchEngineMode.ZALITH && it.installed }
            LaunchEngineMode.MOJO -> cores.firstOrNull { it.mode == LaunchEngineMode.MOJO && it.installed }
            LaunchEngineMode.POJAV -> cores.firstOrNull { it.mode == LaunchEngineMode.POJAV && it.installed }
            LaunchEngineMode.AUTO -> cores.firstOrNull { it.installed }
            LaunchEngineMode.EMBEDDED -> null
        }

        val renderer = RendererBackend.fromId(settings.rendererId)
        LauncherLogger.info(
            "Launch",
            "Конфиг запуска: MC ${server.minecraftVersion} Fabric | ${server.address} | RAM ${settings.ramMaxMb}MB | Рендер: ${renderer.title}"
        )

        if (chosenExternal != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(chosenExternal.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                launchIntent.putExtra("lesonos_profile_dir", instanceDir.absolutePath)
                launchIntent.putExtra("lesonos_server_address", server.address)
                launchIntent.putExtra("lesonos_username", account.displayName)
                launchIntent.putExtra("lesonos_uuid", account.uuid)
                launchIntent.putExtra("lesonos_renderer", renderer.id)
                context.startActivity(launchIntent)
                LauncherLogger.success(
                    "Launch",
                    "Передано управление ядру ${chosenExternal.label}. Профиль 26.3 Fabric синхронизирован в ${instanceDir.absolutePath}"
                )
                return LaunchOutcome.LaunchedExternalCore(chosenExternal.label)
            }
        }

        // Launch embedded fullscreen GameSurfaceActivity (runs JVM if JRE 25 runtime is installed, or shows interactive HUD + core setup)
        val intent = Intent(context, GameSurfaceActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(GameSurfaceActivity.EXTRA_SERVER_ID, server.id)
            putExtra(GameSurfaceActivity.EXTRA_SERVER_NAME, server.name)
            putExtra(GameSurfaceActivity.EXTRA_SERVER_ADDR, server.address)
            putExtra(GameSurfaceActivity.EXTRA_MC_VERSION, server.minecraftVersion)
            putExtra(GameSurfaceActivity.EXTRA_USERNAME, account.displayName)
            putExtra(GameSurfaceActivity.EXTRA_UUID, account.uuid)
            putExtra(GameSurfaceActivity.EXTRA_INSTANCE_DIR, instanceDir.absolutePath)
            putExtra(GameSurfaceActivity.EXTRA_RENDERER, renderer.title)
            putExtra(GameSurfaceActivity.EXTRA_RAM_MB, settings.ramMaxMb)
            putExtra(GameSurfaceActivity.EXTRA_TOUCH_LAYOUT, settings.touchLayoutId)
            putExtra(GameSurfaceActivity.EXTRA_TOUCH_OPACITY, settings.touchOpacity)
            putExtra(GameSurfaceActivity.EXTRA_TOUCH_SCALE, settings.touchScale)
        }
        context.startActivity(intent)
        LauncherLogger.success("Launch", "Открыт встроенный игровой контейнер LesonOS (MC ${server.minecraftVersion} Fabric).")
        return LaunchOutcome.LaunchedEmbeddedSurface
    }

    sealed interface LaunchOutcome {
        data class LaunchedExternalCore(val coreName: String) : LaunchOutcome
        data object LaunchedEmbeddedSurface : LaunchOutcome
    }
}
