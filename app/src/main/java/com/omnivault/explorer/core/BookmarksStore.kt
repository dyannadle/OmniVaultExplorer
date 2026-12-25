package com.omnivault.explorer.core

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists user Bookmarks (including deep Android/data paths) and Recently opened files.
 */
class BookmarksStore(context: Context) {

    private val bookmarksFile = File(context.filesDir, "bookmarks.json")
    private val recentsFile = File(context.filesDir, "recents.json")
    private val root = Environment.getExternalStorageDirectory().absolutePath

    private val _bookmarks = MutableStateFlow<List<BookmarkEntry>>(emptyList())
    val bookmarks: StateFlow<List<BookmarkEntry>> = _bookmarks.asStateFlow()

    private val _recents = MutableStateFlow<List<RecentFileEntry>>(emptyList())
    val recents: StateFlow<List<RecentFileEntry>> = _recents.asStateFlow()

    init {
        loadBookmarks()
        loadRecents()
    }

    private fun defaultBookmarks(): List<BookmarkEntry> = listOf(
        BookmarkEntry("Internal Storage", root, 1L),
        BookmarkEntry("Downloads", "$root/Download", 2L),
        BookmarkEntry("DCIM / Camera", "$root/DCIM/Camera", 3L),
        BookmarkEntry("Movies", "$root/Movies", 4L),
        BookmarkEntry("Android/data", "$root/Android/data", 5L),
        BookmarkEntry("Android/obb", "$root/Android/obb", 6L),
        BookmarkEntry("WhatsApp Media", "$root/Android/media/com.whatsapp/WhatsApp/Media", 7L)
    )

    private fun loadBookmarks() {
        try {
            if (!bookmarksFile.exists()) {
                val defaults = defaultBookmarks()
                saveBookmarks(defaults)
                return
            }
            val arr = JSONArray(bookmarksFile.readText())
            val list = mutableListOf<BookmarkEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(BookmarkEntry(o.getString("label"), o.getString("path"), o.optLong("addedAt", 0L)))
            }
            _bookmarks.value = list
        } catch (_: Throwable) {
            _bookmarks.value = defaultBookmarks()
        }
    }

    private fun saveBookmarks(list: List<BookmarkEntry>) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("label", b.label)
                put("path", b.path)
                put("addedAt", b.addedAt)
            })
        }
        try { bookmarksFile.writeText(arr.toString()) } catch (_: Throwable) {}
        _bookmarks.value = list
    }

    fun isBookmarked(path: String): Boolean = _bookmarks.value.any { it.path == path }

    fun toggleBookmark(path: String) {
        val existing = _bookmarks.value.firstOrNull { it.path == path }
        if (existing != null) {
            saveBookmarks(_bookmarks.value.filterNot { it.path == path })
        } else {
            val label = File(path).name.ifBlank { path }
            saveBookmarks(_bookmarks.value + BookmarkEntry(label, path, System.currentTimeMillis()))
        }
    }

    fun removeBookmark(path: String) {
        saveBookmarks(_bookmarks.value.filterNot { it.path == path })
    }

    private fun loadRecents() {
        try {
            if (!recentsFile.exists()) return
            val arr = JSONArray(recentsFile.readText())
            val list = mutableListOf<RecentFileEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val src = runCatching { FileSource.valueOf(o.optString("source", "LOCAL")) }.getOrDefault(FileSource.LOCAL)
                list.add(RecentFileEntry(o.getString("name"), o.getString("path"), src, o.optLong("openedAt", 0L)))
            }
            _recents.value = list.sortedByDescending { it.openedAt }
        } catch (_: Throwable) {
            _recents.value = emptyList()
        }
    }

    fun recordRecent(entry: FileEntry) {
        if (entry.isDirectory) return
        val newItem = RecentFileEntry(entry.name, entry.path, entry.source, System.currentTimeMillis())
        val updated = (listOf(newItem) + _recents.value.filterNot { it.path == entry.path }).take(40)
        val arr = JSONArray()
        updated.forEach { r ->
            arr.put(JSONObject().apply {
                put("name", r.name)
                put("path", r.path)
                put("source", r.source.name)
                put("openedAt", r.openedAt)
            })
        }
        try { recentsFile.writeText(arr.toString()) } catch (_: Throwable) {}
        _recents.value = updated
    }

    fun clearRecents() {
        try { recentsFile.delete() } catch (_: Throwable) {}
        _recents.value = emptyList()
    }
}
