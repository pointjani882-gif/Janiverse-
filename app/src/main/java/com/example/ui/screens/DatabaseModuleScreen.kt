package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.CustomRecordEntity
import com.example.system.formatBytes
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.components.GlassCard
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack

@Composable
fun DatabaseModuleScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val dbStats by vm.dbStats.collectAsStateWithLifecycle()
    val sqlOutput by vm.sqlQueryOutput.collectAsStateWithLifecycle()
    val customDbs by vm.customDatabases.collectAsStateWithLifecycle()
    val allRecords by vm.customRecords.collectAsStateWithLifecycle()

    var tabIndex by remember { mutableIntStateOf(0) }
    var selectedDb by remember { mutableStateOf<CustomDatabaseEntity?>(null) }
    var recordSearch by remember { mutableStateOf("") }
    var showCreateDb by remember { mutableStateOf(false) }
    var showAddRecord by remember { mutableStateOf<CustomDatabaseEntity?>(null) }
    var editRecordTarget by remember { mutableStateOf<CustomRecordEntity?>(null) }
    var deleteDbTarget by remember { mutableStateOf<CustomDatabaseEntity?>(null) }
    var sqlQuery by remember { mutableStateOf("SELECT name, engineLabel FROM custom_databases;") }

    LaunchedEffect(Unit) { vm.refreshDbStats() }

    Column(modifier = Modifier.fillMaxSize().testTag("database_module_screen")) {
        ModuleTopBar(
            code = ModuleScreen.DATABASE.code,
            title = "Own Database Center",
            subtitle = "100% built-in SQLite WAL • zero external DB",
            onBack = onBack,
            accent = HoloBlue,
            actions = {
                IconButton(onClick = { vm.refreshDbStats() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh DB stats", tint = HoloCyan)
                }
                IconButton(onClick = { vm.createBackup("DB Center Snapshot") }) {
                    Icon(Icons.Default.Backup, contentDescription = "Backup DB now", tint = StatusOnline)
                }
            }
        )

        TabRow(selectedTabIndex = tabIndex, containerColor = VoidBlack, contentColor = HoloBlue) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("My DBs (${customDbs.size})") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Tables") })
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("SQL Console") })
        }

        when (tabIndex) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        GlassCard(accentColor = HoloBlue, borderAlpha = 0.4f) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    StatusPill(label = "SELF-HOSTED SQLITE • NO EXTERNAL DB", color = StatusOnline)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "Create your own local databases & save, search, edit, or export structured records.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = { showCreateDb = true },
                                    modifier = Modifier.testTag("create_custom_db_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("New DB")
                                }
                            }
                        }
                    }

                    val currentDb = selectedDb?.let { sel -> customDbs.find { it.id == sel.id } }
                    if (currentDb != null) {
                        val recs = allRecords.filter {
                            it.databaseId == currentDb.id &&
                                (recordSearch.isBlank() ||
                                    it.recordKey.contains(recordSearch, true) ||
                                    it.payload.contains(recordSearch, true) ||
                                    it.tag.contains(recordSearch, true))
                        }
                        item {
                            SectionHeader(
                                title = "Records in ${currentDb.name}",
                                subtitle = "${recs.size} matching row(s) stored in SQLite",
                                accent = HoloCyan,
                                trailing = {
                                    Row {
                                        TextButton(onClick = {
                                            selectedDb = null
                                            recordSearch = ""
                                        }) { Text("All DBs") }
                                        Button(
                                            onClick = { showAddRecord = currentDb },
                                            modifier = Modifier.testTag("add_record_button"),
                                            colors = ButtonDefaults.buttonColors(containerColor = HoloBlue, contentColor = TextPrimary)
                                        ) {
                                            Text("+ Record")
                                        }
                                    }
                                }
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = recordSearch,
                                onValueChange = { recordSearch = it },
                                placeholder = { Text("Search keys, tags, or JSON payload...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("db_record_search_input")
                            )
                        }
                        if (recs.isEmpty()) {
                            item {
                                GlassCard(accentColor = HoloCyan) {
                                    Text("No matching records. Tap + Record to save data inside '${currentDb.name}'.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                            }
                        } else {
                            items(recs, key = { it.id }) { rec ->
                                GlassCard(accentColor = HoloCyan) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(rec.recordKey, style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                                            StatusPill(label = rec.tag, color = HoloBlue)
                                        }
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText(rec.recordKey, rec.payload))
                                            Toast.makeText(context, "Copied payload", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy record payload", tint = HoloCyan, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { editRecordTarget = rec }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit record", tint = StatusOnline, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { vm.deleteCustomRecord(rec) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete record", tint = TextMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(rec.payload, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                }
                            }
                        }
                    } else {
                        items(customDbs, key = { it.id }) { db ->
                            val count = allRecords.count { it.databaseId == db.id }
                            GlassCard(
                                accentColor = HoloBlue,
                                onClick = { selectedDb = db },
                                modifier = Modifier.testTag("custom_db_card_${db.id}")
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Storage, contentDescription = db.name, tint = HoloBlue, modifier = Modifier.size(28.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(db.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                        Text(db.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                        Spacer(Modifier.height(4.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPill(label = db.engineLabel, color = HoloCyan)
                                            StatusPill(label = "$count rows", color = StatusOnline)
                                        }
                                    }
                                    IconButton(onClick = { vm.exportCustomDbToVault(db) }) {
                                        Icon(Icons.Default.Download, contentDescription = "Export to Personal Cloud", tint = StatusOnline, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { deleteDbTarget = db }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete database", tint = TextMuted, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    dbStats?.let { stats ->
                        item {
                            GlassCard(accentColor = StatusOnline, borderAlpha = 0.4f) {
                                Text("ENGINE DIAGNOSTICS", style = MaterialTheme.typography.titleSmall, color = StatusOnline)
                                Spacer(Modifier.height(6.dp))
                                Text("File: ${stats.dbFileName}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text("Disk Size: ${formatBytes(stats.dbSizeBytes)}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text("Journal Mode: ${stats.journalMode}", style = MaterialTheme.typography.bodySmall, color = HoloCyan)
                                Text("PRAGMA integrity_check: ${stats.integrityResult}", style = MaterialTheme.typography.bodySmall, color = StatusOnline)
                            }
                        }
                        item {
                            SectionHeader(title = "Internal SQLite Tables", subtitle = "Tap any table to query in SQL Console", accent = HoloBlue)
                        }
                        items(stats.tableCounts) { (table, count) ->
                            GlassCard(
                                accentColor = HoloBlue,
                                borderAlpha = 0.25f,
                                onClick = {
                                    sqlQuery = "SELECT * FROM $table LIMIT 20;"
                                    tabIndex = 2
                                    vm.runSqlQuery(sqlQuery)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(table, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    StatusPill(label = "$count rows", color = HoloCyan)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        GlassCard(accentColor = HoloCyan) {
                            Text("READ-ONLY SQLITE CONSOLE", style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                            Text("Run safe SELECT, PRAGMA, or EXPLAIN statements directly against Janiverse's own local database.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = sqlQuery,
                                onValueChange = { sqlQuery = it },
                                label = { Text("SQL Query") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth().testTag("sql_console_input")
                            )
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val presets = listOf(
                                    "DBs" to "SELECT id, name, engineLabel FROM custom_databases;",
                                    "Records" to "SELECT recordKey, tag, payload FROM custom_records LIMIT 20;",
                                    "Cloud" to "SELECT name, folder, sizeBytes FROM cloud_files LIMIT 20;",
                                    "Logs" to "SELECT category, action, severity FROM audit_logs ORDER BY id DESC LIMIT 15;",
                                    "Integrity" to "PRAGMA integrity_check;"
                                )
                                items(presets) { (label, query) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            sqlQuery = query
                                            vm.runSqlQuery(query)
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.runSqlQuery(sqlQuery) },
                                modifier = Modifier.testTag("run_sql_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Run Query")
                            }
                        }
                    }
                    if (sqlOutput.isNotBlank()) {
                        item {
                            GlassCard(accentColor = StatusOnline) {
                                Text("QUERY RESULT", style = MaterialTheme.typography.labelSmall, color = StatusOnline)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = sqlOutput,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDb) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDb = false },
            title = { Text("Create Own Local Database") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Database name (e.g. inventory_db)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createCustomDatabase(name, desc)
                    showCreateDb = false
                }) { Text("Create DB") }
            },
            dismissButton = { TextButton(onClick = { showCreateDb = false }) { Text("Cancel") } }
        )
    }

    showAddRecord?.let { db ->
        var key by remember { mutableStateOf("") }
        var payload by remember { mutableStateOf("") }
        var tag by remember { mutableStateOf("DATA") }
        AlertDialog(
            onDismissRequest = { showAddRecord = null },
            title = { Text("Save Record to ${db.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Key / ID (e.g. note.01)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = payload, onValueChange = { payload = it }, label = { Text("JSON or text value") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveCustomRecord(db.id, key, payload, tag)
                    showAddRecord = null
                }) { Text("Save Record") }
            },
            dismissButton = { TextButton(onClick = { showAddRecord = null }) { Text("Cancel") } }
        )
    }

    editRecordTarget?.let { rec ->
        var key by remember(rec.id) { mutableStateOf(rec.recordKey) }
        var tag by remember(rec.id) { mutableStateOf(rec.tag) }
        var payload by remember(rec.id) { mutableStateOf(rec.payload) }
        AlertDialog(
            onDismissRequest = { editRecordTarget = null },
            title = { Text("Edit Record") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Key / ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = payload, onValueChange = { payload = it }, label = { Text("Payload") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateCustomRecord(rec, key, payload, tag)
                    editRecordTarget = null
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editRecordTarget = null }) { Text("Cancel") } }
        )
    }

    deleteDbTarget?.let { db ->
        AlertDialog(
            onDismissRequest = { deleteDbTarget = null },
            title = { Text("Delete '${db.name}'?", color = HoloCrimson) },
            text = { Text("All records inside this local database will be deleted permanently.") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteCustomDatabase(db)
                        if (selectedDb?.id == db.id) selectedDb = null
                        deleteDbTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCrimson)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteDbTarget = null }) { Text("Cancel") } }
        )
    }
}
