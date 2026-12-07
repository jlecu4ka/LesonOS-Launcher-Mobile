package com.lesonos.launcher.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.lesonos.launcher.data.store.LauncherLogger

/**
 * Handles callbacks from Android PackageInstaller.Session for Split-APK / APKS / XAPK installs.
 */
class ApkInstallStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }
                    LauncherLogger.info("Installer", "Запрошено системное подтверждение установки Split-APK...")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                LauncherLogger.success("Installer", "Minecraft Bedrock успешно установлен через PackageInstaller!")
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                LauncherLogger.warn("Installer", "Установка отменена пользователем.")
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                LauncherLogger.error(
                    "Installer",
                    "Конфликт подписи APK ($message). Если стоит неофициальный Minecraft, удалите его перед установкой из Google Play."
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                LauncherLogger.error("Installer", "APK несовместим с архитектурой устройства ($message).")
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                LauncherLogger.error("Installer", "Недостаточно памяти на устройстве для установки ($message).")
            }
            else -> {
                LauncherLogger.error("Installer", "Ошибка установки (код $status): $message")
            }
        }
    }
}
