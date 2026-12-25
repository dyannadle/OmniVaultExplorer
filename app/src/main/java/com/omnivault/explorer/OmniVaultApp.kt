package com.omnivault.explorer

import android.app.Application
import com.omnivault.explorer.core.BookmarksStore
import com.omnivault.explorer.core.RecoveryManager
import com.omnivault.explorer.core.StorageRepository
import com.omnivault.explorer.server.LinkBridgeStore
import com.omnivault.explorer.shizuku.ShizukuBridge

class OmniVaultApp : Application() {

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

    override fun onCreate() {
        super.onCreate()
        instance = this
        shizukuBridge = ShizukuBridge(this)
        shizukuBridge.register()
        storageRepository = StorageRepository(this, shizukuBridge)
        recoveryManager = RecoveryManager(this, shizukuBridge)
        linkBridgeStore = LinkBridgeStore(this)
        bookmarksStore = BookmarksStore(this)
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
