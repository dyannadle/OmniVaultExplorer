package com.omnivault.explorer.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ClipboardEntry(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val pinned: Boolean = false,
    val savedAt: Long = System.currentTimeMillis()
)

class ClipboardHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_clip_history", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<ClipboardEntry>> = _items.asStateFlow()

    private fun load(): List<ClipboardEntry> {
        val raw = prefs.getString("clips", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                ClipboardEntry(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    text = o.optString("text"),
                    pinned = o.optBoolean("pinned", false),
                    savedAt = o.optLong("savedAt", 0L)
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist(list: List<ClipboardEntry>) {
        val sorted = list.sortedByDescending { it.pinned }.take(50)
        val arr = JSONArray()
        sorted.forEach {
            arr.put(JSONObject().put("id", it.id).put("text", it.text).put("pinned", it.pinned).put("savedAt", it.savedAt))
        }
        prefs.edit().putString("clips", arr.toString()).apply()
        _items.value = sorted
    }

    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val deduped = _items.value.filterNot { it.text == t }
        persist(listOf(ClipboardEntry(text = t)) + deduped)
    }

    fun togglePin(id: String) {
        persist(_items.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it })
    }

    fun remove(id: String) {
        persist(_items.value.filterNot { it.id == id })
    }

    fun clearUnpinned() {
        persist(_items.value.filter { it.pinned })
    }
}
