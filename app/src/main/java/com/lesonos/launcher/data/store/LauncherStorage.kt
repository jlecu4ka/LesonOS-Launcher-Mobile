package com.lesonos.launcher.data.store

import android.app.ActivityManager
import android.content.Context
import com.lesonos.launcher.data.model.Account
import com.lesonos.launcher.data.model.GooglePlayAccount
import com.lesonos.launcher.data.model.LauncherSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LauncherStorage(private val context: Context) {

    private val prefs = context.getSharedPreferences("lesonos_launcher_prefs", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val totalDeviceRamMb: Int by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val mb = (info.totalMem / (1024L * 1024L)).toInt()
        if (mb > 512) mb else 4096
    }

    fun recommendedMaxRamMb(): Int {
        val cap = ((totalDeviceRamMb * 0.55).toInt() / 256) * 256
        return cap.coerceIn(1024, 6144)
    }

    fun loadSettings(): LauncherSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return LauncherSettings(
            ramMaxMb = recommendedMaxRamMb().coerceAtMost(3072),
            ramMinMb = 1024
        )
        return runCatching { json.decodeFromString<LauncherSettings>(raw) }
            .getOrElse { LauncherSettings(ramMaxMb = recommendedMaxRamMb().coerceAtMost(3072)) }
    }

    fun saveSettings(settings: LauncherSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    fun loadAccounts(): List<Account> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<Account>>(raw) }.getOrDefault(emptyList())
    }

    fun saveAccounts(accounts: List<Account>) {
        prefs.edit().putString(KEY_ACCOUNTS, json.encodeToString(accounts)).apply()
    }

    fun getSelectedAccountUuid(): String? = prefs.getString(KEY_SELECTED_UUID, null)

    fun setSelectedAccountUuid(uuid: String?) {
        prefs.edit().putString(KEY_SELECTED_UUID, uuid).apply()
    }

    fun loadGooglePlayAccount(): GooglePlayAccount? {
        val raw = prefs.getString(KEY_GPLAY_ACCOUNT, null) ?: return null
        return runCatching { json.decodeFromString<GooglePlayAccount>(raw) }.getOrNull()
    }

    fun saveGooglePlayAccount(account: GooglePlayAccount?) {
        if (account == null) {
            prefs.edit().remove(KEY_GPLAY_ACCOUNT).apply()
        } else {
            prefs.edit().putString(KEY_GPLAY_ACCOUNT, json.encodeToString(account)).apply()
        }
    }

    fun upsertAccount(account: Account): Pair<Account, List<Account>> {
        val existing = loadAccounts().filterNot {
            it.uuid.equals(account.uuid, ignoreCase = true) ||
                (it.type == account.type && it.username.equals(account.username, ignoreCase = true))
        }
        val updated = listOf(account) + existing
        saveAccounts(updated)
        setSelectedAccountUuid(account.uuid)
        return account to updated
    }

    fun removeAccount(uuid: String): Pair<Account?, List<Account>> {
        val remaining = loadAccounts().filterNot { it.uuid.equals(uuid, ignoreCase = true) }
        saveAccounts(remaining)
        val currentSelected = getSelectedAccountUuid()
        val nextSelected = if (currentSelected.equals(uuid, ignoreCase = true)) {
            remaining.firstOrNull()?.also { setSelectedAccountUuid(it.uuid) }
                ?: run { setSelectedAccountUuid(null); null }
        } else {
            remaining.firstOrNull { it.uuid.equals(currentSelected, ignoreCase = true) }
                ?: remaining.firstOrNull()?.also { setSelectedAccountUuid(it.uuid) }
        }
        return nextSelected to remaining
    }

    companion object {
        private const val KEY_SETTINGS = "settings_v1"
        private const val KEY_ACCOUNTS = "accounts_v1"
        private const val KEY_SELECTED_UUID = "selected_account_uuid"
        private const val KEY_GPLAY_ACCOUNT = "google_play_account_v1"
    }
}
