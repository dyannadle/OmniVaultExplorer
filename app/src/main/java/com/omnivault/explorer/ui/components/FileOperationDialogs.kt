package com.omnivault.explorer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.database.OperationHistoryEntity
import com.omnivault.explorer.domain.model.ConflictPolicy
import com.omnivault.explorer.domain.model.OperationProgress
import com.omnivault.explorer.domain.model.OperationStatus
import com.omnivault.explorer.ui.theme.*

@Composable
fun FileConflictDialog(
    conflictCount: Int,
    sampleName: String,
    sourceSize: Long?,
    destSize: Long?,
    onSelectPolicy: (ConflictPolicy) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("File Already Exists", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (conflictCount > 1) "$conflictCount item(s) already exist in this folder (including \"$sampleName\"). Choose how to handle conflicts:"
                    else "\"$sampleName\" already exists in this folder. Choose what to do:",
                    fontSize = 12.sp,
                    color = TextPrimary
                )
                if (sourceSize != null || destSize != null) {
                    Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Source size: ${sourceSize?.let { FileUtils.formatBytes(it) } ?: "Unknown"}", fontSize = 11.sp, color = AccentCyan)
                            Text("Existing size: ${destSize?.let { FileUtils.formatBytes(it) } ?: "Unknown"}", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
                Button(onClick = { onSelectPolicy(ConflictPolicy.KEEP_BOTH) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Keep Both (Auto-Rename)", fontSize = 12.sp)
                }
                OutlinedButton(onClick = { onSelectPolicy(ConflictPolicy.REPLACE) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Replace Existing", fontSize = 12.sp, color = AccentRose)
                }
                OutlinedButton(onClick = { onSelectPolicy(ConflictPolicy.SKIP) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Skip Conflicts", fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun OperationQueueSheetDialog(
    activeOps: List<OperationProgress>,
    history: List<OperationHistoryEntity>,
    onCancelOp: (String) -> Unit,
    onDismissCompleted: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f))
                .systemBarsPadding()
                .padding(12.dp)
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
                            Icon(Icons.Default.SwapVert, null, tint = AccentCyan)
                            Text("Operation Queue & History", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent / Active (${activeOps.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentCyan)
                        TextButton(onClick = onDismissCompleted) { Text("Clear Finished", fontSize = 11.sp) }
                    }

                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(activeOps, key = { it.operationId }) { op ->
                            val tint = when (op.status) {
                                OperationStatus.COMPLETED -> AccentGreen
                                OperationStatus.PARTIAL -> AccentAmber
                                OperationStatus.FAILED, OperationStatus.CANCELLED -> AccentRose
                                else -> AccentCyan
                            }
                            Surface(shape = RoundedCornerShape(12.dp), color = BgDeep, border = BorderStroke(1.dp, tint.copy(alpha = 0.5f))) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${op.type.label} — ${op.status.name}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = tint)
                                        if (op.status == OperationStatus.RUNNING) {
                                            TextButton(onClick = { onCancelOp(op.operationId) }) {
                                                Text("Cancel", fontSize = 11.sp, color = AccentRose)
                                            }
                                        }
                                    }
                                    if (op.currentFileName.isNotBlank()) {
                                        Text(op.currentFileName, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    LinearProgressIndicator(progress = { op.byteFraction }, modifier = Modifier.fillMaxWidth(), color = tint)
                                    Text(
                                        op.summary.ifBlank { "${FileUtils.formatBytes(op.bytesCopied)} / ${FileUtils.formatBytes(op.totalBytes)} (${op.completedItems}/${op.totalItems})" },
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                    op.errors.take(3).forEach { e ->
                                        Text("• ${e.itemName}: ${e.reason}", fontSize = 10.sp, color = AccentRose)
                                    }
                                }
                            }
                        }

                        if (history.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text("Persisted Room History (${history.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentViolet)
                            }
                            items(history, key = { it.id }) { h ->
                                Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(h.summary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                            Text("${h.operationType} • ${h.itemCount} item(s)", fontSize = 10.sp, color = TextSecondary)
                                        }
                                        Text(h.status, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (h.status == "COMPLETED") AccentGreen else AccentAmber)
                                    }
                                }
                            }
                        }

                        if (activeOps.isEmpty() && history.isEmpty()) {
                            item { Text("No file operations yet.", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(12.dp)) }
                        }
                    }
                }
            }
        }
    }
}
