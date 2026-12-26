package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.system.ExternalDriveFile
import com.example.system.formatBytes
import com.example.ui.JaniverseViewModel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack

/**
 * Zero-permission External Drive / SD Card / USB Hard Drive / PC Folder mount card.
 * Re-checks accessibility and re-lists saved data whenever the drive is removed & re-inserted.
 */
@Composable
fun ExternalDriveCard(
    vm: JaniverseViewModel,
    modifier: Modifier = Modifier
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isConnected by vm.isExternalDriveConnected.collectAsStateWithLifecycle()
    val driveFiles by vm.externalDriveFiles.collectAsStateWithLifecycle()
    val isBusy by vm.isVaultBusy.collectAsStateWithLifecycle()

    var pendingDriveType by remember { mutableStateOf("SD_CARD") }
    var showExportPw by remember { mutableStateOf(false) }
    var recoverTarget by remember { mutableStateOf<ExternalDriveFile?>(null) }

    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            vm.connectExternalDrive(uri, pendingDriveType)
        }
    }

    val hasMount = settings.externalDriveUri.isNotBlank()
    val statusColor = when {
        !hasMount -> HoloBlue
        isConnected -> StatusOnline
        else -> StatusWarning
    }
    val statusLabel = when {
        !hasMount -> "NOT MOUNTED"
        isConnected -> "CONNECTED"
        else -> "UNPLUGGED"
    }

    GlassCard(
        modifier = modifier.testTag("external_drive_card"),
        accentColor = statusColor,
        borderAlpha = 0.42f
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("EXTERNAL DRIVE / SD CARD", style = MaterialTheme.typography.titleSmall, color = statusColor)
                Text(
                    if (hasMount) settings.externalDriveLabel
                    else "Mount SD Card, USB Hard Drive, or PC Folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusPill(statusLabel, statusColor)
        }

        Spacer(Modifier.height(8.dp))

        // Connect choice buttons (SD Card / Hard Drive / PC Folder)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = {
                    pendingDriveType = "SD_CARD"
                    treeLauncher.launch(null)
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("connect_sd_card_button")
            ) {
                Icon(Icons.Default.SdStorage, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("SD Card", maxLines = 1, style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = {
                    pendingDriveType = "HARD_DRIVE"
                    treeLauncher.launch(null)
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("connect_hard_drive_button")
            ) {
                Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Hard Drive", maxLines = 1, style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = {
                    pendingDriveType = "PC_FOLDER"
                    treeLauncher.launch(null)
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("connect_pc_folder_button")
            ) {
                Icon(Icons.Default.Computer, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("PC Folder", maxLines = 1, style = MaterialTheme.typography.labelSmall)
            }
        }

        if (hasMount) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { vm.syncCloudFilesToExternalDrive() },
                    enabled = isConnected && !isBusy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sync_to_drive_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export Files", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = { showExportPw = true },
                    enabled = isConnected && !isBusy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_jnvault_to_drive_button")
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save .jnvault", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { vm.refreshExternalDrive() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Re-scan drive", tint = HoloCyan)
                }
                IconButton(onClick = { vm.disconnectExternalDrive() }) {
                    Icon(Icons.Default.LinkOff, contentDescription = "Unmount drive", tint = StatusOffline)
                }
            }

            if (!isConnected) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Drive unplugged or unavailable. Plug the SD card / hard drive back in and tap Refresh to see all saved data again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusWarning
                )
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Files on Drive (${driveFiles.size}):",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                Spacer(Modifier.height(4.dp))
                if (driveFiles.isEmpty()) {
                    Text(
                        "Mounted folder is empty. Tap Export Files or Save .jnvault above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    driveFiles.take(8).forEach { file ->
                        val isVault = file.name.endsWith(".jnvault", ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(DeepSpace.copy(alpha = 0.72f))
                                .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    if (isVault) Icons.Default.Lock else Icons.Default.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (isVault) HoloCyan else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        file.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (file.isDirectory) "Folder" else formatBytes(file.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                            }
                            if (!file.isDirectory) {
                                TextButton(
                                    onClick = {
                                        if (isVault) recoverTarget = file
                                        else vm.importDriveFileToCloud(file)
                                    }
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isVault) "Recover" else "Import", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportPw) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExportPw = false },
            title = { Text("Save Encrypted .jnvault to Drive") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Writes a compressed AES-256-GCM .jnvault archive directly to ${settings.externalDriveLabel}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { Text("Recovery Password (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.exportEncryptedVaultToExternalDrive(pw)
                        showExportPw = false
                    },
                    enabled = pw.length >= 6
                ) { Text("Encrypt & Save") }
            },
            dismissButton = { TextButton(onClick = { showExportPw = false }) { Text("Cancel") } }
        )
    }

    recoverTarget?.let { target ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { recoverTarget = null },
            title = { Text("Recover ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the recovery password for this .jnvault archive.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { Text("Recovery Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.restoreEncryptedVaultFromUri(target.uri, pw)
                        recoverTarget = null
                    },
                    enabled = pw.isNotBlank()
                ) { Text("Decrypt & Recover") }
            },
            dismissButton = { TextButton(onClick = { recoverTarget = null }) { Text("Cancel") } }
        )
    }
}
