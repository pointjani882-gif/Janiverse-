package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JaniverseDao {
    // --- Chat ---
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeChatMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    suspend fun getAllChatMessages(): List<ChatMessageEntity>

    @Insert
    suspend fun insertChatMessage(msg: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()

    // --- Memory & Knowledge Base ---
    @Query("SELECT * FROM memory_notes ORDER BY updatedAt DESC")
    fun observeMemoryNotes(): Flow<List<MemoryNoteEntity>>

    @Query("SELECT * FROM memory_notes ORDER BY updatedAt DESC")
    suspend fun getAllMemoryNotes(): List<MemoryNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemoryNote(note: MemoryNoteEntity): Long

    @Delete
    suspend fun deleteMemoryNote(note: MemoryNoteEntity)

    // --- Personal Cloud File Index ---
    @Query("SELECT * FROM cloud_files ORDER BY isFolder DESC, name ASC")
    fun observeAllCloudFiles(): Flow<List<CloudFileEntity>>

    @Query("SELECT * FROM cloud_files WHERE folder = :folder ORDER BY isFolder DESC, name ASC")
    fun observeCloudFilesInFolder(folder: String): Flow<List<CloudFileEntity>>

    @Query("SELECT * FROM cloud_files")
    suspend fun getAllCloudFiles(): List<CloudFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCloudFile(file: CloudFileEntity): Long

    @Update
    suspend fun updateCloudFile(file: CloudFileEntity)

    @Delete
    suspend fun deleteCloudFile(file: CloudFileEntity)

    @Query("DELETE FROM cloud_files WHERE folder = :folderPrefix OR folder LIKE :folderPrefix || '/%' OR relativePath = :relativePath")
    suspend fun deleteCloudFolderCascade(folderPrefix: String, relativePath: String)

    // --- Self-Hosted Custom User Databases ---
    @Query("SELECT * FROM custom_databases ORDER BY createdAt DESC")
    fun observeCustomDatabases(): Flow<List<CustomDatabaseEntity>>

    @Query("SELECT * FROM custom_databases ORDER BY createdAt DESC")
    suspend fun getAllCustomDatabases(): List<CustomDatabaseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomDatabase(db: CustomDatabaseEntity): Long

    @Delete
    suspend fun deleteCustomDatabase(db: CustomDatabaseEntity)

    @Query("SELECT * FROM custom_records WHERE databaseId = :databaseId ORDER BY updatedAt DESC")
    fun observeRecordsForDatabase(databaseId: Long): Flow<List<CustomRecordEntity>>

    @Query("SELECT * FROM custom_records WHERE databaseId = :databaseId ORDER BY updatedAt DESC")
    suspend fun getRecordsForDatabase(databaseId: Long): List<CustomRecordEntity>

    @Query("SELECT * FROM custom_records ORDER BY updatedAt DESC")
    fun observeAllCustomRecords(): Flow<List<CustomRecordEntity>>

    @Query("SELECT * FROM custom_records")
    suspend fun getAllCustomRecords(): List<CustomRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomRecord(record: CustomRecordEntity): Long

    @Update
    suspend fun updateCustomRecord(record: CustomRecordEntity)

    @Delete
    suspend fun deleteCustomRecord(record: CustomRecordEntity)

    @Query("DELETE FROM custom_records WHERE databaseId = :databaseId")
    suspend fun deleteRecordsForDatabase(databaseId: Long)

    @Query("DELETE FROM custom_records WHERE id = :id AND databaseId = :databaseId")
    suspend fun deleteCustomRecordByIdAndDb(id: Long, databaseId: Long): Int

    // --- Automation ---
    @Query("SELECT * FROM automation_tasks ORDER BY id ASC")
    fun observeAutomations(): Flow<List<AutomationTaskEntity>>

    @Query("SELECT * FROM automation_tasks ORDER BY id ASC")
    suspend fun getAllAutomations(): List<AutomationTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAutomation(task: AutomationTaskEntity): Long

    @Update
    suspend fun updateAutomation(task: AutomationTaskEntity)

    @Delete
    suspend fun deleteAutomation(task: AutomationTaskEntity)

    // --- Audit Logs ---
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 250")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 250")
    suspend fun getRecentAuditLogs(): List<AuditLogEntity>

    @Insert
    suspend fun insertAuditLog(log: AuditLogEntity): Long

    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogs()

    // --- Nodes ---
    @Query("SELECT * FROM nodes ORDER BY id ASC")
    fun observeNodes(): Flow<List<NodeEntity>>

    @Query("SELECT * FROM nodes ORDER BY id ASC")
    suspend fun getAllNodes(): List<NodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNode(node: NodeEntity)

    // --- Managed Items (Sites, Apps, Backups, Plugins) ---
    @Query("SELECT * FROM managed_items WHERE itemType = :type ORDER BY updatedAt DESC")
    fun observeManagedItems(type: String): Flow<List<ManagedItemEntity>>

    @Query("SELECT * FROM managed_items ORDER BY updatedAt DESC")
    fun observeAllManagedItems(): Flow<List<ManagedItemEntity>>

    @Query("SELECT * FROM managed_items WHERE itemType = :type ORDER BY updatedAt DESC")
    suspend fun getManagedItemsByType(type: String): List<ManagedItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertManagedItem(item: ManagedItemEntity): Long

    @Update
    suspend fun updateManagedItem(item: ManagedItemEntity)

    @Delete
    suspend fun deleteManagedItem(item: ManagedItemEntity)

    // --- Communication Center ---
    @Query("SELECT * FROM comm_messages ORDER BY timestamp ASC")
    fun observeCommMessages(): Flow<List<CommMessageEntity>>

    @Query("SELECT * FROM comm_messages ORDER BY timestamp ASC")
    suspend fun getAllCommMessages(): List<CommMessageEntity>

    @Insert
    suspend fun insertCommMessage(msg: CommMessageEntity): Long

    @Query("DELETE FROM comm_messages")
    suspend fun clearCommMessages()

    // --- Live Table Counts for Database Center ---
    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun countChatMessages(): Int

    @Query("SELECT COUNT(*) FROM memory_notes")
    suspend fun countMemoryNotes(): Int

    @Query("SELECT COUNT(*) FROM cloud_files")
    suspend fun countCloudFiles(): Int

    @Query("SELECT COUNT(*) FROM custom_databases")
    suspend fun countCustomDatabases(): Int

    @Query("SELECT COUNT(*) FROM custom_records")
    suspend fun countCustomRecords(): Int

    @Query("SELECT COUNT(*) FROM automation_tasks")
    suspend fun countAutomations(): Int

    @Query("SELECT COUNT(*) FROM audit_logs")
    suspend fun countAuditLogs(): Int

    @Query("SELECT COUNT(*) FROM nodes")
    suspend fun countNodes(): Int

    @Query("SELECT COUNT(*) FROM managed_items")
    suspend fun countManagedItems(): Int

    @Query("SELECT COUNT(*) FROM comm_messages")
    suspend fun countCommMessages(): Int

    // --- V3.0: Built Apps & External Connected Apps ---
    @Query("SELECT * FROM built_apps ORDER BY updatedAt DESC")
    fun observeBuiltApps(): Flow<List<BuiltAppEntity>>

    @Query("SELECT * FROM built_apps ORDER BY updatedAt DESC")
    suspend fun getAllBuiltApps(): List<BuiltAppEntity>

    @Query("SELECT * FROM built_apps WHERE appId = :appId LIMIT 1")
    suspend fun getBuiltAppById(appId: String): BuiltAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBuiltApp(app: BuiltAppEntity)

    @Delete
    suspend fun deleteBuiltApp(app: BuiltAppEntity)

    // --- V3.0: Hashed Scoped API Keys ---
    @Query("SELECT * FROM api_keys ORDER BY createdAt DESC")
    fun observeApiKeys(): Flow<List<ApiKeyEntity>>

    @Query("SELECT * FROM api_keys ORDER BY createdAt DESC")
    suspend fun getAllApiKeys(): List<ApiKeyEntity>

    @Query("SELECT * FROM api_keys WHERE appId = :appId ORDER BY createdAt DESC")
    suspend fun getApiKeysForApp(appId: String): List<ApiKeyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApiKey(key: ApiKeyEntity): Long

    @Update
    suspend fun updateApiKey(key: ApiKeyEntity)

    @Delete
    suspend fun deleteApiKey(key: ApiKeyEntity)

    // --- V3.0: Connection Requests ---
    @Query("SELECT * FROM connection_requests ORDER BY timestamp DESC")
    fun observeConnectionRequests(): Flow<List<ConnectionRequestEntity>>

    @Query("SELECT * FROM connection_requests ORDER BY timestamp DESC")
    suspend fun getAllConnectionRequests(): List<ConnectionRequestEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConnectionRequest(req: ConnectionRequestEntity): Long

    @Update
    suspend fun updateConnectionRequest(req: ConnectionRequestEntity)

    @Delete
    suspend fun deleteConnectionRequest(req: ConnectionRequestEntity)

    // --- V3.0: API Usage Analytics ---
    @Query("SELECT * FROM api_usage_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeApiUsageLogs(): Flow<List<ApiUsageLogEntity>>

    @Query("SELECT COUNT(*) FROM api_usage_logs")
    suspend fun countApiUsageLogs(): Int

    @Insert
    suspend fun insertApiUsageLog(log: ApiUsageLogEntity): Long

    @Query("DELETE FROM api_usage_logs")
    suspend fun clearApiUsageLogs()

    @Query("SELECT COUNT(*) FROM built_apps")
    suspend fun countBuiltApps(): Int

    @Query("SELECT COUNT(*) FROM api_keys")
    suspend fun countApiKeys(): Int

    @Query("SELECT COUNT(*) FROM connection_requests")
    suspend fun countConnectionRequests(): Int
}

