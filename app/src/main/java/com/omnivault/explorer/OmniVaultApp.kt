package com.omnivault.explorer

import android.app.Application
import com.omnivault.explorer.core.AppSettingsStore
import com.omnivault.explorer.core.BookmarksStore
import com.omnivault.explorer.core.ClipboardHistoryStore
import com.omnivault.explorer.core.RecoveryManager
import com.omnivault.explorer.core.RemotePlayRequest
import com.omnivault.explorer.core.StorageRepository
import com.omnivault.explorer.network.NetworkDiscoveryManager
import com.omnivault.explorer.network.clients.NetworkSharesStore
import com.omnivault.explorer.server.LinkBridgeStore
import com.omnivault.explorer.shizuku.ShizukuBridge
import com.omnivault.explorer.tools.FolderSyncStore
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltAndroidApp
class OmniVaultApp : Application() {

    @javax.inject.Inject lateinit var fileOperationEngine: com.omnivault.explorer.domain.repository.FileOperationRepository
    @javax.inject.Inject lateinit var metadataDatabase: com.omnivault.explorer.core.database.OmniVaultDatabase
    @javax.inject.Inject lateinit var organizationRepository: com.omnivault.explorer.data.repositories.ExplorerOrganizationRepository

    lateinit var shizukuBridge: ShizukuBridge
        private set
    lateinit var storageRepository: StorageRepository
        private set
    lateinit var recoveryManager: RecoveryManager
        private set
    lateinit var linkBridgeStore: LinkBridgeStore
        private set
    lateinit var bookmarksStore: BookmarksStore
        private set
    lateinit var networkDiscovery: NetworkDiscoveryManager
        private set
    lateinit var settingsStore: AppSettingsStore
        private set
    lateinit var networkSharesStore: NetworkSharesStore
        private set
    lateinit var folderSyncStore: FolderSyncStore
        private set
    lateinit var clipboardHistoryStore: ClipboardHistoryStore
        private set
    lateinit var vaultSecurityStore: com.omnivault.explorer.tools.VaultSecurityStore
        private set
    lateinit var automationRulesStore: com.omnivault.explorer.tools.AutomationRulesStore
        private set
    lateinit var cloudAccountStore: com.omnivault.explorer.network.clients.CloudAccountStore
        private set

    private val _incomingRemotePlay = MutableStateFlow<RemotePlayRequest?>(null)
    val incomingRemotePlay: StateFlow<RemotePlayRequest?> = _incomingRemotePlay.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        instance = this
        installCrashLogger()
        settingsStore = AppSettingsStore(this)
        networkSharesStore = NetworkSharesStore(this)
        folderSyncStore = FolderSyncStore(this)
        clipboardHistoryStore = ClipboardHistoryStore(this)
        vaultSecurityStore = com.omnivault.explorer.tools.VaultSecurityStore(this)
        automationRulesStore = com.omnivault.explorer.tools.AutomationRulesStore(this)
        cloudAccountStore = com.omnivault.explorer.network.clients.CloudAccountStore(this)
        shizukuBridge = ShizukuBridge(this)
        shizukuBridge.register()
        storageRepository = StorageRepository(this, shizukuBridge)
        recoveryManager = RecoveryManager(this, shizukuBridge)
        linkBridgeStore = LinkBridgeStore(this)
        bookmarksStore = BookmarksStore(this)
        networkDiscovery = NetworkDiscoveryManager(this)
    }

    fun publishRemotePlay(req: RemotePlayRequest) {
        _incomingRemotePlay.value = req
    }

    fun consumeRemotePlay() {
        _incomingRemotePlay.value = null
    }

    fun readCrashHistory(): List<String> =
        com.omnivault.explorer.core.CrashReportStore.readEntries(File(filesDir, "crash_history.log"))

    fun readLastCrashLog(): String? {
        return readCrashHistory().firstOrNull() ?: runCatching {
            val f = File(filesDir, "last_crash.txt")
            if (f.exists() && f.length() > 0) f.readText() else null
        }.getOrNull()
    }

    fun clearLastCrashLog() {
        runCatching { File(filesDir, "last_crash.txt").delete() }
        runCatching { File(filesDir, "crash_history.log").delete() }
    }

    private fun installCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
                val entry = com.omnivault.explorer.core.CrashReportStore.formatEntry(
                    timestamp = stamp,
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    apiLevel = android.os.Build.VERSION.SDK_INT,
                    threadName = thread.name,
                    stackTrace = sw.toString()
                )
                com.omnivault.explorer.core.CrashReportStore.appendRolling(File(filesDir, "crash_history.log"), entry)
                File(filesDir, "last_crash.txt").writeText(entry)
            } catch (_: Throwable) {
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun onTerminate() {
        shizukuBridge.unregister()
        super.onTerminate()
    }

    companion object {
        lateinit var instance: OmniVaultApp
            private set
    }
}
