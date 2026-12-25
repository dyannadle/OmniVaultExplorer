package com.omnivault.explorer.server

import android.content.Context
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.SharedLinkItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Shared live link/clipboard store between the phone app and the TV localhost browser.
 * Persists items to JSON so links survive app restarts.
 */
class LinkBridgeStore(context: Context) {

    private val storeFile = File(context.filesDir, "tv_link_bridge.json")
    private val lock = Any()

    private val _items = MutableStateFlow<List<SharedLinkItem>>(emptyList())
    val items: StateFlow<List<SharedLinkItem>> = _items.asStateFlow()

    init {
        load()
    }

    private fun load() {
        synchronized(lock) {
            try {
                if (!storeFile.exists()) return
                val arr = JSONArray(storeFile.readText())
                val list = mutableListOf<SharedLinkItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        SharedLinkItem(
                            id = o.getString("id"),
                            content = o.getString("content"),
                            isUrl = o.getBoolean("isUrl"),
                            sender = o.optString("sender", "Phone"),
                            timestamp = o.getLong("timestamp")
                        )
                    )
                }
                _items.value = list.sortedByDescending { it.timestamp }
            } catch (_: Throwable) {
                _items.value = emptyList()
            }
        }
    }

    private fun save(list: List<SharedLinkItem>) {
        val arr = JSONArray()
        for (item in list.take(100)) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("content", item.content)
                    put("isUrl", item.isUrl)
                    put("sender", item.sender)
                    put("timestamp", item.timestamp)
                }
            )
        }
        try {
            storeFile.writeText(arr.toString())
        } catch (_: Throwable) {
        }
        _items.value = list.take(100)
    }

    fun addItem(rawContent: String, sender: String): SharedLinkItem? {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) return null
        val isUrl = FileUtils.looksLikeUrl(trimmed)
        val content = if (isUrl) FileUtils.normalizeUrl(trimmed) else trimmed
        val item = SharedLinkItem(
            id = UUID.randomUUID().toString(),
            content = content,
            isUrl = isUrl,
            sender = sender,
            timestamp = System.currentTimeMillis()
        )
        synchronized(lock) {
            val updated = listOf(item) + _items.value.filterNot { it.content == item.content }
            save(updated)
        }
        return item
    }

    fun removeItem(id: String) {
        synchronized(lock) {
            save(_items.value.filterNot { it.id == id })
        }
    }

    fun clearAll() {
        synchronized(lock) {
            save(emptyList())
        }
    }

    fun toJsonArray(): JSONArray {
        val arr = JSONArray()
        for (item in _items.value) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("content", item.content)
                    put("isUrl", item.isUrl)
                    put("sender", item.sender)
                    put("timestamp", item.timestamp)
                }
            )
        }
        return arr
    }
}
