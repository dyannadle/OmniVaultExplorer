package com.omnivault.explorer.feature.home

import android.os.Environment
import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnivault.explorer.core.BookmarksStore
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.database.FavoriteDao
import com.omnivault.explorer.core.database.FavoriteEntity
import com.omnivault.explorer.core.database.RecentFileDao
import com.omnivault.explorer.core.database.RecentFileEntity
import com.omnivault.explorer.core.datastore.PreferencesDataStore
import com.omnivault.explorer.core.datastore.UserPreferences
import com.omnivault.explorer.core.permissions.PermissionState
import com.omnivault.explorer.core.permissions.PermissionStatusManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class HomeRecentFile(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val modifiedAt: Long
)

data class HomeUiState(
    val isLoading: Boolean = true,
    val hasAllFilesAccess: Boolean = false,
    val accessSummary: String = "Checking...",
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val recentFiles: List<HomeRecentFile> = emptyList(),
    val quickFolders: List<Pair<String, String>> = emptyList(),
    val error: String? = null
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val preferencesDataStore: PreferencesDataStore,
    private val permissionStatusManager: PermissionStatusManager,
    private val favoriteDao: FavoriteDao,
    private val recentFileDao: RecentFileDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val userPreferences: StateFlow<UserPreferences> = preferencesDataStore.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val roomFavorites: StateFlow<List<FavoriteEntity>> = favoriteDao.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val roomRecents: StateFlow<List<RecentFileEntity>> = recentFileDao.observeRecent(12)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refresh()
    }

    fun refresh(hasShizuku: Boolean = false, hasRoot: Boolean = false) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val statuses = permissionStatusManager.getAllStatuses()
                    val allFiles = statuses.firstOrNull { it.id == "all_files" }?.state == PermissionState.GRANTED
                    val rootDir = Environment.getExternalStorageDirectory()
                    val stat = StatFs(rootDir.path)
                    val total = stat.totalBytes
                    val free = stat.availableBytes

                    val quick = listOf(
                        "Internal" to rootDir.absolutePath,
                        "Download" to File(rootDir, "Download").absolutePath,
                        "DCIM" to File(rootDir, "DCIM").absolutePath,
                        "Movies" to File(rootDir, "Movies").absolutePath,
                        "Documents" to File(rootDir, "Documents").absolutePath,
                        "Music" to File(rootDir, "Music").absolutePath
                    ).filter { File(it.second).exists() }

                    val recent = if (allFiles) {
                        scanRecentAccessibleFiles(rootDir, limit = 12)
                    } else emptyList()

                    HomeUiState(
                        isLoading = false,
                        hasAllFilesAccess = allFiles,
                        accessSummary = PermissionStatusManager.summarizeAccessMode(allFiles, hasShizuku, hasRoot),
                        totalBytes = total,
                        freeBytes = free,
                        recentFiles = recent,
                        quickFolders = quick
                    )
                }.getOrElse { err ->
                    HomeUiState(isLoading = false, error = err.message ?: "Unable to read storage stats")
                }
            }
            _uiState.value = result
        }
    }

    private fun scanRecentAccessibleFiles(root: File, limit: Int): List<HomeRecentFile> {
        val candidates = mutableListOf<HomeRecentFile>()
        val folders = listOf("Download", "DCIM/Camera", "Pictures", "Movies", "Documents", "Music")
        for (rel in folders) {
            val dir = File(root, rel)
            if (!dir.exists() || !dir.isDirectory) continue
            dir.listFiles()?.forEach { f ->
                if (f.isFile && !f.name.startsWith(".") && !f.name.endsWith(".ovault", true)) {
                    candidates.add(HomeRecentFile(f.name, f.absolutePath, f.length(), f.lastModified()))
                }
            }
        }
        return candidates.sortedByDescending { it.modifiedAt }.take(limit)
    }
}
