package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.db.CloudFileEntity
import com.example.system.formatBytes
import com.example.ui.JaniverseViewModel
import com.example.ui.components.ExternalDriveCard
import com.example.ui.components.GlassCard
import com.example.ui.components.QuickActionChip
import com.example.ui.components.StatusPill
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack

private fun CloudFileEntity.isTextEditable(): Boolean {
    return !isFolder && (
        mimeType.startsWith("text/") ||
            mimeType == "application/json" ||
            name.endsWith(".md", true) ||
            name.endsWith(".py", true) ||
            name.endsWith(".sh", true) ||
            name.endsWith(".yml", true) ||
            name.endsWith(".yaml", true) ||
            name.endsWith(".conf", true)
        )
}

@Composable
fun CloudVaultScreen(vm: JaniverseViewModel) {
    val context = LocalContext.current
    val allFiles by vm.cloudFiles.collectAsStateWithLifecycle()
    val vaultBytes by vm.vaultTotalBytes.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val isDriveConnected by vm.isExternalDriveConnected.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var currentFolder by remember { mutableStateOf("/") }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("ALL") }
    var showNewFolder by remember { mutableStateOf(false) }
    var showNewNote by remember { mutableStateOf(false) }
    var showDrivePanel by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<CloudFileEntity?>(null) }
    var previewText by remember { mutableStateOf("") }
    var isEditingPreview by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CloudFileEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CloudFileEntity?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.importFileToCloud(it, currentFolder) }
    }
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importFileToCloud(it, currentFolder) }
    }

    val visibleItems = remember(allFiles, currentFolder, searchQuery, activeFilter) {
        val base = if (searchQuery.isNotBlank() || activeFilter != "ALL") {
            allFiles
        } else {
            allFiles.filter { it.folder == currentFolder }
        }
        base.filter { item ->
            val matchSearch = searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true)
            val matchFilter = when (activeFilter) {
                "DOCS" -> !item.isFolder && (item.isTextEditable() || item.mimeType == "application/pdf")
                "IMAGES" -> !item.isFolder && item.mimeType.startsWith("image/")
                "VIDEO" -> !item.isFolder && item.mimeType.startsWith("video/")
                "AUDIO" -> !item.isFolder && item.mimeType.startsWith("audio/")
                "BACKUPS" -> item.folder.startsWith("/backups")
                "PRIVATE" -> !item.isFolder && item.isPrivate
                else -> true
            }
            matchSearch && matchFilter
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("cloud_vault_screen")
    ) {
        GlassCard(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            accentColor = HoloCyan,
            borderAlpha = 0.4f
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MOD 03 • OWN CLOUD VAULT", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text(
                        "${formatBytes(vaultBytes)} stored locally • ${formatBytes(telemetry.storageFreeBytes)} device free",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                StatusPill(label = "LOCAL ONLY", color = StatusOnline)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { telemetry.storageUsedFraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                color = HoloCyan,
                trackColor = VoidBlack
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Path: filesDir/janiverse_cloud${if (currentFolder == "/") "" else currentFolder}",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                QuickActionChip(
                    label = "Upload File",
                    icon = Icons.Default.UploadFile,
                    accent = HoloCyan,
                    onClick = { docPicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("cloud_upload_file_btn")
                )
            }
            item {
                QuickActionChip(
                    label = "Add Media",
                    icon = Icons.Default.Image,
                    accent = HoloBlue,
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                    modifier = Modifier.testTag("cloud_upload_media_btn")
                )
            }
            item {
                QuickActionChip(
                    label = "New Note",
                    icon = Icons.Default.NoteAdd,
                    accent = StatusOnline,
                    onClick = { showNewNote = true },
                    modifier = Modifier.testTag("cloud_new_note_btn")
                )
            }
            item {
                QuickActionChip(
                    label = "New Folder",
                    icon = Icons.Default.CreateNewFolder,
                    accent = HoloCyan,
                    onClick = { showNewFolder = true },
                    modifier = Modifier.testTag("cloud_new_folder_btn")
                )
            }
            item {
                QuickActionChip(
                    label = when {
                        isDriveConnected -> "Drive ON"
                        settings.externalDriveUri.isNotBlank() -> "Drive OFF"
                        else -> "SD / Drive"
                    },
                    icon = Icons.Default.SdStorage,
                    accent = if (isDriveConnected) StatusOnline else HoloBlue,
                    onClick = {
                        showDrivePanel = !showDrivePanel
                        if (showDrivePanel) vm.refreshExternalDrive()
                    },
                    modifier = Modifier.testTag("cloud_external_drive_btn")
                )
            }
        }

        if (showDrivePanel) {
            ExternalDriveCard(
                vm = vm,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Spacer(Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(listOf("ALL", "DOCS", "IMAGES", "VIDEO", "AUDIO", "BACKUPS", "PRIVATE")) { f ->
                FilterChip(
                    selected = activeFilter == f,
                    onClick = { activeFilter = f },
                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (currentFolder != "/" && searchQuery.isBlank() && activeFilter == "ALL") {
                IconButton(onClick = {
                    val parent = currentFolder.substringBeforeLast("/", "")
                    currentFolder = if (parent.isBlank()) "/" else parent
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent folder", tint = HoloCyan)
                }
            }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search your Personal Cloud...") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("cloud_search_input")
            )
        }

        if (visibleItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(accentColor = HoloBlue) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Icon(Icons.Default.Folder, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No matching files in your vault", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Upload photos, documents, or create notes directly inside Janiverse's own local cloud storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visibleItems, key = { it.id }) { item ->
                    val icon = when {
                        item.isFolder -> Icons.Default.Folder
                        item.mimeType.startsWith("image/") -> Icons.Default.Image
                        item.mimeType.startsWith("video/") -> Icons.Default.VideoFile
                        item.mimeType.startsWith("audio/") -> Icons.Default.AudioFile
                        else -> Icons.Default.Description
                    }
                    GlassCard(
                        accentColor = if (item.isFolder) HoloBlue else if (item.isPrivate) HoloCyan else StatusOnline,
                        onClick = {
                            if (item.isFolder) {
                                activeFilter = "ALL"
                                searchQuery = ""
                                currentFolder = if (item.folder == "/") "/${item.name}" else "${item.folder.trimEnd('/')}/${item.name}"
                            } else {
                                previewItem = item
                                previewText = ""
                                isEditingPreview = false
                                if (item.isTextEditable()) {
                                    vm.readVaultText(item) { previewText = it }
                                }
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, contentDescription = item.mimeType, tint = if (item.isFolder) HoloBlue else HoloCyan, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = if (item.isFolder) "Folder • ${item.folder}" else "${formatBytes(item.sizeBytes)} • ${item.folder}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!item.isFolder) {
                                IconButton(onClick = { renameTarget = item }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename file", tint = HoloBlue, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { vm.toggleVaultPrivacy(item) }) {
                                    Icon(
                                        imageVector = if (item.isPrivate) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = "Toggle AI privacy lock",
                                        tint = if (item.isPrivate) HoloCrimson else StatusOnline,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = {
                                    vm.buildShareIntent(item)?.let { intent ->
                                        context.startActivity(android.content.Intent.createChooser(intent, "Share ${item.name}"))
                                    }
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Share file", tint = HoloCyan, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { deleteTarget = item }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete item", tint = TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolder) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = { Text("Create Vault Folder") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    vm.createVaultFolder(currentFolder, name)
                    showNewFolder = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolder = false }) { Text("Cancel") } }
        )
    }

    if (showNewNote) {
        var name by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewNote = false },
            title = { Text("Save File in Own Cloud") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Filename (e.g. notes.txt)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("File content") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveNoteToCloud(currentFolder, name.ifBlank { "note_${System.currentTimeMillis()}.txt" }, body, isPrivate = true)
                    showNewNote = false
                }) { Text("Save to Cloud") }
            },
            dismissButton = { TextButton(onClick = { showNewNote = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        var nextName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = nextName,
                    onValueChange = { nextName = it },
                    label = { Text("New filename") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.renameVaultItem(target, nextName)
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    previewItem?.let { item ->
        AlertDialog(
            onDismissRequest = {
                previewItem = null
                isEditingPreview = false
            },
            title = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.mimeType.startsWith("image/")) {
                        val file = remember(item.relativePath) { vm.repo.cloud.resolveSafeFile(item.relativePath) }
                        AsyncImage(
                            model = file,
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(10.dp))
                        )
                    } else if (item.isTextEditable()) {
                        if (isEditingPreview) {
                            OutlinedTextField(
                                value = previewText,
                                onValueChange = { previewText = it },
                                minLines = 6,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text(previewText.ifBlank { "(Empty file)" }, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                    } else {
                        Text("Binary file preview unavailable. Tap Share to open with another app.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Text("Size: ${formatBytes(item.sizeBytes)}\nMIME: ${item.mimeType}\nSHA-256: ${item.sha256.take(24)}...", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.isTextEditable()) {
                            TextButton(onClick = {
                                if (isEditingPreview) {
                                    vm.updateVaultText(item, previewText)
                                    isEditingPreview = false
                                } else {
                                    isEditingPreview = true
                                }
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isEditingPreview) "Save Changes" else "Edit File")
                            }
                        }
                        if (item.sha256.isNotBlank()) {
                            TextButton(onClick = { vm.verifyVaultFile(item) }) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Verify")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.buildShareIntent(item)?.let { intent ->
                        context.startActivity(android.content.Intent.createChooser(intent, "Export ${item.name}"))
                    }
                }) { Text("Share / Export") }
            },
            dismissButton = {
                TextButton(onClick = {
                    previewItem = null
                    isEditingPreview = false
                }) { Text("Close") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete from Cloud Vault?", color = HoloCrimson) },
            text = { Text("Permanently remove '${target.name}' from local storage?") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteVaultItem(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCrimson)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}
