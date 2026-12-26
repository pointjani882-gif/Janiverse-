package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.JaniverseRepository
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.CustomRecordEntity
import com.example.system.CloudStorageManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JaniverseSystemTest {

    @Test
    fun `cloud vault saves reads edits renames verifies sha256 and blocks traversal`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cloud = CloudStorageManager(context)

        val saved = cloud.saveTextFile("/test_notes", "hello.txt", "Janiverse Own Cloud")
        assertEquals("Janiverse Own Cloud", cloud.readTextFile(saved.relativePath))
        assertTrue(cloud.verifySha256(saved.relativePath, saved.sha256))

        val edited = cloud.overwriteTextFile(saved.relativePath, "Updated Self-Hosted Data")
        assertEquals("Updated Self-Hosted Data", cloud.readTextFile(edited.relativePath))
        assertTrue(cloud.verifySha256(edited.relativePath, edited.sha256))

        val (newName, newRel) = cloud.renameRelative(edited.relativePath, "renamed_note.txt")
        assertEquals("renamed_note.txt", newName)
        assertEquals("Updated Self-Hosted Data", cloud.readTextFile(newRel))

        var blocked = false
        try {
            cloud.resolveSafeFile("../../etc/passwd")
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Path traversal must throw SecurityException", blocked)

        assertTrue(cloud.deleteRelative(newRel))
    }

    @Test
    fun `own database supports custom db crud backup restore and blocks destructive sql`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        val dbId = repo.dao.insertCustomDatabase(
            CustomDatabaseEntity(name = "test_inventory_db", description = "Local test database")
        )
        val recId = repo.dao.insertCustomRecord(
            CustomRecordEntity(databaseId = dbId, recordKey = "item.1", payload = """{"qty":5}""", tag = "TEST")
        )

        val fetched = repo.dao.getRecordsForDatabase(dbId)
        assertEquals(1, fetched.size)
        assertEquals("item.1", fetched.first().recordKey)

        // Update record
        repo.dao.updateCustomRecord(fetched.first().copy(payload = """{"qty":9}"""))
        assertEquals("""{"qty":9}""", repo.dao.getRecordsForDatabase(dbId).first().payload)

        // Read-only SQL console allows SELECT
        val selectRes = repo.runReadOnlySqlQuery("SELECT recordKey, payload FROM custom_records WHERE id = $recId;")
        assertTrue(selectRes.isSuccess)
        assertEquals(1, selectRes.getOrThrow().second.size)

        // Read-only SQL console blocks DROP
        val dropRes = repo.runReadOnlySqlQuery("DROP TABLE custom_records;")
        assertTrue(dropRes.isFailure)

        // Backup & verify & restore
        val snap = repo.createBackupSnapshot("Unit Test Snapshot").getOrThrow()
        assertTrue(repo.verifyBackup(snap))

        repo.dao.deleteCustomRecord(repo.dao.getRecordsForDatabase(dbId).first())
        assertTrue(repo.dao.getRecordsForDatabase(dbId).isEmpty())

        val restoreRes = repo.restoreBackup(snap)
        assertTrue(restoreRes.isSuccess)
        assertEquals(1, repo.dao.getRecordsForDatabase(dbId).size)
    }

    @Test
    fun `local ai engine answers system queries and proposes backup action`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        val reportReply = repo.sendAiPrompt("system report", useExternalEndpoint = false, allowPrivateForThisCall = false)
        assertEquals("local_engine", reportReply.provider)
        assertTrue(reportReply.text.contains("SYSTEM REPORT"))

        val backupReply = repo.sendAiPrompt("backup database", useExternalEndpoint = false, allowPrivateForThisCall = false)
        assertNotNull(backupReply.proposedAction)
        assertEquals("BACKUP_DB", backupReply.proposedAction?.actionType)
        assertFalse(backupReply.proposedAction!!.isDestructive)
    }
}
