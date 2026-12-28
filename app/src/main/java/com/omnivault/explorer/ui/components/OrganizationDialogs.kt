package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

/**
 * Full edge-to-edge Phase 3 Organization Hub:
 * 1) Collections (references without moving originals)
 * 2) Tags (filter files by tag, remove tag)
 * 3) Favorites & Room Recents (vault excluded)
 * 4) Saved Searches (re-run or delete)
 */
@Composable
fun CollectionsAndTagsDialog(
    initialTab: Int = 0,
    onJumpToFolder: (String) -> Unit,
    onRunSavedSearch: ((query: String, scopeUri: String?) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val org = OmniVaultApp.instance.organizationRepository
    val collections by org.collections.collectAsState(initial = emptyList())
    val allItems by org.allCollectionItems.collectAsState(initial = emptyList())
    val allTags by org.allTags.collectAsState(initial = emptyList())
    val favorites by org.favorites.collectAsState(initial = emptyList())
    val recents by org.recents.collectAsState(initial = emptyList())
    val savedSearches by org.savedSearches.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableStateOf(initialTab) }
    var newColName by remember { mutableStateOf("") }
    var selectedCollectionId by remember { mutableStateOf<Long?>(null) }
    var selectedTagFilter by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .systemBarsPadding()
                .imePadding()
                .padding(10.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(18.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CollectionsBookmark, null, tint = AccentCyan)
                            Text("Collections, Tags & Saved", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                    }

                    ScrollableTabRow(selectedTabIndex = tabIndex, containerColor = BgDeep, edgePadding = 4.dp) {
                        Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Collections (${collections.size})", fontSize = 11.sp) })
                        Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Tags (${allTags.map { it.tag }.distinct().size})", fontSize = 11.sp) })
                        Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Favs & Recents", fontSize = 11.sp) })
                        Tab(selected = tabIndex == 3, onClick = { tabIndex = 3 }, text = { Text("Searches (${savedSearches.size})", fontSize = 11.sp) })
                    }

                    when (tabIndex) {
                        0 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = newColName,
                                    onValueChange = { newColName = it },
                                    placeholder = { Text("New collection (e.g. Work, Taxes, Trip)...", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    scope.launch {
                                        val id = org.createCollection(newColName)
                                        if (id != null) {
                                            newColName = ""
                                            selectedCollectionId = id
                                        } else {
                                            Toast.makeText(context, "Enter a valid collection name (no slashes)", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }) { Text("Add", fontSize = 11.sp) }
                            }

                            Text("Collections group references without moving or duplicating original files.", fontSize = 10.sp, color = TextSecondary)

                            if (selectedCollectionId != null) {
                                val col = collections.firstOrNull { it.id == selectedCollectionId }
                                val itemsInCol = allItems.filter { it.collectionId == selectedCollectionId }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { selectedCollectionId = null }) { Text("← All Collections") }
                                    Text(col?.name ?: "", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 13.sp)
                                }
                                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(itemsInCol, key = { "${it.collectionId}_${it.fileUri}" }) { ci ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BgDeep,
                                            border = BorderStroke(1.dp, BorderSubtle),
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                val target = if (ci.isDirectory) ci.fileUri else File(ci.fileUri).parent ?: ci.fileUri
                                                onJumpToFolder(target)
                                                onDismiss()
                                            }
                                        ) {
                                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(if (ci.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(ci.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(ci.sizeBytes?.let { FileUtils.formatBytes(it) } ?: "Folder", fontSize = 10.sp, color = TextSecondary)
                                                }
                                                IconButton(modifier = Modifier.size(28.dp), onClick = {
                                                    scope.launch { org.removeFromCollection(ci.collectionId, ci.fileUri) }
                                                }) { Icon(Icons.Default.Close, "Remove ref", tint = AccentRose, modifier = Modifier.size(16.dp)) }
                                            }
                                        }
                                    }
                                    if (itemsInCol.isEmpty()) item { Text("Empty collection. In Files, tap any file → 'Collect / Tag'.", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(12.dp)) }
                                }
                            } else {
                                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(collections, key = { it.id }) { c ->
                                        val count = allItems.count { it.collectionId == c.id }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = BgDeep,
                                            border = BorderStroke(1.dp, BorderSubtle),
                                            modifier = Modifier.fillMaxWidth().clickable { selectedCollectionId = c.id }
                                        ) {
                                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.FolderSpecial, null, tint = AccentCyan, modifier = Modifier.size(22.dp))
                                                Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(c.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                                    Text("$count referenced item(s)", fontSize = 10.sp, color = TextSecondary)
                                                }
                                                IconButton(onClick = { scope.launch { org.deleteCollection(c.id) } }) {
                                                    Icon(Icons.Default.Delete, "Delete collection", tint = AccentRose, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                    if (collections.isEmpty()) item { Text("No collections yet. Create one above!", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(12.dp)) }
                                }
                            }
                        }

                        1 -> {
                            val distinctTags = allTags.groupBy { it.tag }.mapValues { it.value.size }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(selected = selectedTagFilter == null, onClick = { selectedTagFilter = null }, label = { Text("All (${allTags.size})", fontSize = 10.sp) })
                                }
                                items(distinctTags.entries.toList()) { (tag, cnt) ->
                                    FilterChip(
                                        selected = selectedTagFilter == tag,
                                        onClick = { selectedTagFilter = if (selectedTagFilter == tag) null else tag },
                                        label = { Text("#$tag ($cnt)", fontSize = 10.sp) }
                                    )
                                }
                            }
                            val shownTags = if (selectedTagFilter == null) allTags else allTags.filter { it.tag == selectedTagFilter }
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(shownTags, key = { it.id }) { t ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = BgDeep,
                                        border = BorderStroke(1.dp, BorderSubtle),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            val f = File(t.fileUri)
                                            onJumpToFolder(if (f.isDirectory) f.absolutePath else f.parent ?: f.absolutePath)
                                            onDismiss()
                                        }
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("#${t.tag}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentViolet, modifier = Modifier.background(AccentViolet.copy(alpha = 0.14f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(File(t.fileUri).name, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            IconButton(modifier = Modifier.size(26.dp), onClick = { scope.launch { org.removeTagById(t.id) } }) {
                                                Icon(Icons.Default.Close, "Remove tag", tint = AccentRose, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                                if (shownTags.isEmpty()) item { Text("No tagged files yet. In Files, tap any item → 'Collect / Tag'.", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(12.dp)) }
                            }
                        }

                        2 -> {
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                item { Text("Favorites (${favorites.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentAmber) }
                                items(favorites, key = { it.uri }) { fav ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            onJumpToFolder(if (fav.isDirectory) fav.uri else File(fav.uri).parent ?: fav.uri)
                                            onDismiss()
                                        }
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Star, null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(fav.label, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            IconButton(modifier = Modifier.size(26.dp), onClick = { scope.launch { org.removeFavorite(fav.uri) } }) {
                                                Icon(Icons.Default.Close, "Remove", tint = AccentRose, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                                item {
                                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Recent Opens (${recents.size}) — Vault Excluded", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentCyan)
                                        if (recents.isNotEmpty()) TextButton(onClick = { scope.launch { org.clearRecents() } }) { Text("Clear", fontSize = 10.sp) }
                                    }
                                }
                                items(recents, key = { it.uri }) { r ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            onJumpToFolder(File(r.uri).parent ?: r.uri)
                                            onDismiss()
                                        }
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.History, null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(r.name, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(r.sizeBytes?.let { FileUtils.formatBytes(it) } ?: "Unknown size", fontSize = 10.sp, color = TextSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        3 -> {
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(savedSearches, key = { it.id }) { s ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            onRunSavedSearch?.invoke(s.query, s.scopeUri)
                                            onDismiss()
                                        }
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Search, null, tint = AccentGreen, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(s.query, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                                Text(s.scopeUri?.substringAfterLast('/') ?: "All Storage", fontSize = 10.sp, color = TextSecondary)
                                            }
                                            IconButton(modifier = Modifier.size(26.dp), onClick = { scope.launch { org.deleteSavedSearch(s.id) } }) {
                                                Icon(Icons.Default.Delete, "Delete", tint = AccentRose, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                                if (savedSearches.isEmpty()) item { Text("No saved searches yet. Tap the bookmark icon in Search to save a query!", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(12.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Quick single- or multi-file sheet to toggle Favorite, attach custom Tags, and add to Collections. */
@Composable
fun AddToCollectionAndTagDialog(
    entries: List<FileEntry>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val org = OmniVaultApp.instance.organizationRepository
    val collections by org.collections.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var tagInput by remember { mutableStateOf("") }
    var newColInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Text(
                if (entries.size == 1) "Organize \"${entries.first().name}\"" else "Organize ${entries.size} Selected Items",
                color = AccentCyan, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entries.size == 1) {
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                        scope.launch {
                            val added = org.toggleFavorite(entries.first())
                            Toast.makeText(context, if (added) "Added to Favorites" else "Removed from Favorites", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Default.Star, null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Toggle Favorite (Room)", fontSize = 12.sp)
                    }
                }

                Text("Add Tag:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = tagInput, onValueChange = { tagInput = it }, placeholder = { Text("e.g. work, tax, keep", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        scope.launch {
                            val saved = org.addTagToEntries(entries, tagInput)
                            if (saved != null) {
                                tagInput = ""
                                Toast.makeText(context, "Tagged #$saved", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Enter a valid tag", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text("Tag", fontSize = 11.sp) }
                }

                Text("Add to Collection:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = newColInput, onValueChange = { newColInput = it }, placeholder = { Text("New collection name", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        scope.launch {
                            val id = org.createCollection(newColInput)
                            if (id != null) {
                                org.addEntriesToCollection(id, entries)
                                newColInput = ""
                                Toast.makeText(context, "Created & added!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text("Create", fontSize = 11.sp) }
                }
                collections.take(5).forEach { c ->
                    Surface(
                        shape = RoundedCornerShape(8.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth().clickable {
                            scope.launch {
                                org.addEntriesToCollection(c.id, entries)
                                Toast.makeText(context, "Added to \"${c.name}\"", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        }
                    ) {
                        Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderSpecial, null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(c.name, fontSize = 12.sp, color = TextPrimary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
