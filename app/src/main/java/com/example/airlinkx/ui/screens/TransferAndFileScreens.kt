package com.example.airlinkx.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.airlinkx.connect.IncomingTransferConsentRequest
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.screen.ScreenshotEditor
import com.example.airlinkx.transfer.ChunkedFileProtocol
import com.example.airlinkx.transfer.StagedLocalFile
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.airlinkx.ui.components.formatBytes
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy950
import com.example.ui.theme.Rose400
import com.example.ui.theme.Sky400
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FileManagerScreen(
    stagedFiles: List<StagedLocalFile>,
    availableStorageBytes: Long,
    selectedPeer: DiscoveredPeer?,
    onAddPickedUris: (List<Uri>) -> Unit,
    onRemoveStaged: (String) -> Unit,
    onSendAll: () -> Unit,
    onStageLocalFile: (File) -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var receivedRefreshTick by remember { mutableIntStateOf(0) }
    var receivedFiles by remember { mutableStateOf<List<File>>(emptyList()) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onAddPickedUris(uris)
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri?.let { uri ->
            scope.launch(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                    uri,
                    DocumentsContract.getTreeDocumentId(uri)
                )
                val childUris = mutableListOf<Uri>()
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(0)
                        val mime = cursor.getString(1)
                        if (mime != DocumentsContract.Document.MIME_TYPE_DIR) {
                            childUris.add(DocumentsContract.buildDocumentUriUsingTree(uri, docId))
                        }
                    }
                }
                if (childUris.isNotEmpty()) {
                    withContext(Dispatchers.Main) { onAddPickedUris(childUris) }
                }
            }
        }
    }

    LaunchedEffect(receivedRefreshTick) {
        receivedFiles = withContext(Dispatchers.IO) {
            ChunkedFileProtocol.receivedDir(context)
                .listFiles()
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(
                title = s.fileManagerTitle,
                subtitle = "Available Storage: ${formatBytes(availableStorageBytes)}",
                icon = Icons.Default.FolderOpen
            )

            GlassCard(accentBorder = true) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.weight(1f).testTag("pick_files_saf_btn")
                    ) {
                        Icon(Icons.Default.InsertDriveFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.pickFiles, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier.weight(1f).testTag("pick_folder_saf_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.pickFolder)
                    }
                }
            }

            // Staged Queue
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Staged for Air Transfer (${stagedFiles.size})", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = onSendAll,
                        enabled = stagedFiles.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("send_staged_files_btn")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sendSelected, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = selectedPeer?.let { "Target: ${it.displayName} (${it.hostAddress}:${it.port})" }
                        ?: "Tip: Select a receiver in Air Connect or start Browser Receiver.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Sky400
                )
                Spacer(Modifier.height(10.dp))
                if (stagedFiles.isEmpty()) {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    stagedFiles.forEach { file ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = Cyan400)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(file.fileName, style = MaterialTheme.typography.bodyLarge)
                                Text("${file.mimeType} • ${formatBytes(file.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRemoveStaged(file.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = s.delete, tint = Rose400)
                            }
                        }
                    }
                }
            }

            // Received Files
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Verified Received Files (${receivedFiles.size})", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { receivedRefreshTick++ }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (receivedFiles.isEmpty()) {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    receivedFiles.forEach { rf ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Emerald400)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rf.name, style = MaterialTheme.typography.bodyLarge)
                                Text(formatBytes(rf.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onStageLocalFile(rf) }) {
                                Icon(Icons.Default.Send, contentDescription = "Re-send", tint = Cyan400)
                            }
                            IconButton(onClick = {
                                context.startActivity(Intent.createChooser(ScreenshotEditor.createShareIntent(context, rf, "*/*"), s.share))
                            }) {
                                Icon(Icons.Default.Share, contentDescription = s.share, tint = Sky400)
                            }
                            IconButton(onClick = {
                                scope.launch(Dispatchers.IO) {
                                    rf.delete()
                                    withContext(Dispatchers.Main) { receivedRefreshTick++ }
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = s.delete, tint = Rose400)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransferCenterScreen(
    transfers: List<TransferItem>,
    pendingConsent: IncomingTransferConsentRequest?,
    onResolveConsent: (Boolean) -> Unit,
    onPause: (String) -> Unit,
    onResumeOrRetry: (TransferItem) -> Unit,
    onCancel: (String) -> Unit,
    onSendStaged: () -> Unit
) {
    val s = LocalAppStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(
                title = s.transferCenterTitle,
                icon = Icons.Default.SwapHoriz,
                trailing = {
                    Button(
                        onClick = onSendStaged,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.testTag("transfer_center_send_btn")
                    ) {
                        Text(s.sendSelected, fontWeight = FontWeight.Bold)
                    }
                }
            )

            // Explicit Receiver Consent Prompt
            if (pendingConsent != null) {
                GlassCard(accentBorder = true) {
                    Text(s.incomingApprovalTitle, style = MaterialTheme.typography.titleLarge, color = Cyan400)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${pendingConsent.handshake.senderName} (${pendingConsent.remoteAddress}) wants to send ${pendingConsent.handshake.fileName} (${formatBytes(pendingConsent.handshake.sizeBytes)})",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "SHA-256: ${pendingConsent.handshake.sha256}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Sky400
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onResolveConsent(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald400, contentColor = Navy950),
                            modifier = Modifier.testTag("approve_incoming_transfer_btn")
                        ) {
                            Text(s.approve, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { onResolveConsent(false) },
                            modifier = Modifier.testTag("reject_incoming_transfer_btn")
                        ) {
                            Text(s.reject, color = Rose400)
                        }
                    }
                }
            }

            if (transfers.isEmpty()) {
                GlassCard {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                transfers.forEach { item ->
                    val progress = if (item.sizeBytes > 0) (item.bytesTransferred.toFloat() / item.sizeBytes).coerceIn(0f, 1f) else 0f
                    GlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${item.direction.name}: ${item.fileName}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${item.peerName} • ${s.channelLabel(item.channel)} • ${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = s.transferStatusLabel(item.status),
                                active = item.status == TransferStatus.COMPLETED || item.status == TransferStatus.TRANSFERRING,
                                activeColor = if (item.status == TransferStatus.COMPLETED) Emerald400 else Cyan400,
                                inactiveColor = if (item.status == TransferStatus.FAILED) Rose400 else Amber400
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))

                        if (item.status == TransferStatus.TRANSFERRING) {
                            Text(
                                text = "Speed: ${formatBytes(item.speedBytesPerSec)}/s • ETA: ${item.etaSeconds}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = Sky400
                            )
                        }
                        if (item.sha256Verified.isNotBlank()) {
                            Text(
                                text = "Verified SHA-256: ${item.sha256Verified.take(24)}...",
                                style = MaterialTheme.typography.labelSmall,
                                color = Emerald400
                            )
                        }
                        if (item.errorMessage != null) {
                            Text(
                                text = item.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = Rose400
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (item.status == TransferStatus.TRANSFERRING) {
                                OutlinedButton(onClick = { onPause(item.id) }, modifier = Modifier.testTag("pause_transfer_${item.id}")) {
                                    Icon(Icons.Default.Pause, contentDescription = s.pause, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(s.pause)
                                }
                            }
                            if (item.status == TransferStatus.PAUSED || item.status == TransferStatus.FAILED) {
                                OutlinedButton(onClick = { onResumeOrRetry(item) }, modifier = Modifier.testTag("retry_transfer_${item.id}")) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = s.resume, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (item.status == TransferStatus.PAUSED) s.resume else s.retry)
                                }
                            }
                            if (item.status == TransferStatus.TRANSFERRING || item.status == TransferStatus.PAUSED || item.status == TransferStatus.QUEUED) {
                                OutlinedButton(onClick = { onCancel(item.id) }) {
                                    Icon(Icons.Default.Cancel, contentDescription = s.cancel, modifier = Modifier.size(16.dp), tint = Rose400)
                                    Spacer(Modifier.width(4.dp))
                                    Text(s.cancel, color = Rose400)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
