package com.omnivault.explorer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.StorageAnalysis
import com.omnivault.explorer.tools.StorageIntelligence
import com.omnivault.explorer.tools.TreemapNode
import com.omnivault.explorer.ui.theme.*
import java.util.Locale

/**
 * Interactive Phase 5 Visual Storage Treemap card powered by [StorageIntelligence.computeTreemapLayout].
 * Users can toggle between Folders and Categories and tap any tile to inspect its share or jump to the folder.
 */
@Composable
fun StorageTreemapCard(
    analysis: StorageAnalysis,
    onJumpToFolder: ((String) -> Unit)? = null
) {
    var mode by remember { mutableStateOf(0) } // 0 = Folders, 1 = Categories
    var selectedNode by remember(analysis, mode) { mutableStateOf<TreemapNode?>(null) }

    val nodes = remember(analysis, mode) {
        if (mode == 0 && analysis.folders.isNotEmpty()) {
            analysis.folders.map {
                TreemapNode(
                    label = it.name,
                    path = it.path,
                    bytes = it.bytes,
                    colorHex = it.colorHex,
                    isFolder = true
                )
            }
        } else {
            analysis.categories.map {
                TreemapNode(
                    label = it.label,
                    path = null,
                    bytes = it.bytes,
                    colorHex = it.colorHex,
                    isFolder = false
                )
            }
        }
    }

    val total = remember(nodes) { nodes.sumOf { it.bytes }.coerceAtLeast(1L) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.GridView, null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                    Text("Storage Treemap", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        enabled = analysis.folders.isNotEmpty(),
                        label = { Text("Folders", fontSize = 10.sp) }
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = { Text("Types", fontSize = 10.sp) }
                    )
                }
            }

            if (nodes.isEmpty()) {
                Text("No non-empty items to visualize.", fontSize = 12.sp, color = TextSecondary)
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgDeep)
                ) {
                    val widthDp = maxWidth
                    val heightDp = maxHeight
                    val rects = remember(nodes, widthDp, heightDp) {
                        StorageIntelligence.computeTreemapLayout(nodes, widthDp.value, heightDp.value)
                    }
                    rects.forEach { r ->
                        val isSel = selectedNode == r.node
                        val pct = (r.node.bytes * 100.0) / total
                        val showLabel = r.w >= 48f && r.h >= 34f
                        val showSize = r.w >= 64f && r.h >= 50f
                        Box(
                            modifier = Modifier
                                .offset(x = r.x.dp, y = r.y.dp)
                                .size(width = maxOf(r.w, 1f).dp, height = maxOf(r.h, 1f).dp)
                                .padding(1.5.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(r.node.colorHex).copy(alpha = if (isSel) 0.96f else 0.78f))
                                .border(
                                    width = if (isSel) 2.dp else 0.5.dp,
                                    color = if (isSel) Color.White else Color.Black.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { selectedNode = r.node }
                                .padding(horizontal = 5.dp, vertical = 4.dp)
                        ) {
                            if (showLabel) {
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        r.node.label,
                                        color = Color(0xFF07111E),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (showSize) {
                                        Text(
                                            "${FileUtils.formatBytes(r.node.bytes)} (${String.format(Locale.US, "%.0f%%", pct)})",
                                            color = Color(0xFF0B192C),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            selectedNode?.let { sel ->
                val pct = String.format(Locale.US, "%.1f%%", (sel.bytes * 100.0) / total)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgDeep,
                    border = BorderStroke(1.dp, Color(sel.colorHex).copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(sel.colorHex))
                        )
                        Column(Modifier.weight(1f)) {
                            Text(sel.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${FileUtils.formatBytes(sel.bytes)} • $pct of scanned data", fontSize = 10.sp, color = TextSecondary)
                        }
                        val target = sel.path
                        if (sel.isFolder && target != null && onJumpToFolder != null && sel.label != "(Root files)" && sel.label != "(Other)") {
                            TextButton(onClick = { onJumpToFolder(target) }) {
                                Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(14.dp), tint = AccentCyan)
                                Spacer(Modifier.width(4.dp))
                                Text("Open", fontSize = 11.sp, color = AccentCyan)
                            }
                        }
                    }
                }
            } ?: run {
                Text("Tap any block to inspect size share or jump straight into a folder.", fontSize = 10.sp, color = TextSecondary)
            }
        }
    }
}
