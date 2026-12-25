package com.dayflow.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DatabaseBackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val db by lazy { File(folder.root, "dayflow_database") }
    private val root by lazy { File(folder.root, "backups") }

    private fun backup(version: Int?) = DatabaseBackup.beforeVersionChange(db, root, 3) { version }
    private fun copies() = root.listFiles().orEmpty().sortedBy { it.name }

    @Test
    fun `copies database and wal before upgrade, downgrade and when unreadable`() {
        db.writeText("main")
        File(db.path + "-wal").writeText("wal")
        backup(2)
        backup(4)
        backup(null)
        assertEquals(listOf("v2", "v4", "vunknown"), copies().map { it.name.substringBefore('-') })
        copies().forEach {
            assertEquals("main", File(it, "dayflow_database").readText())
            assertEquals("wal", File(it, "dayflow_database-wal").readText())
        }
    }

    @Test
    fun `does nothing for a missing, new or current database`() {
        backup(2)
        db.writeText("main")
        backup(0)
        backup(3)
        assertEquals(0, copies().size)
    }

    @Test
    fun `no second copy of identical bytes, but a new one after a change`() {
        db.writeText("main")
        backup(2)
        backup(2)
        assertEquals(1, copies().size)
        Thread.sleep(2) // directory names carry milliseconds
        db.writeText("changed")
        backup(2)
        assertEquals(2, copies().size)
    }

    @Test
    fun `failing to copy throws`() {
        db.writeText("main")
        root.writeText("a file where the directory should be")
        assertThrows(IOException::class.java) { backup(2) }
    }
}
