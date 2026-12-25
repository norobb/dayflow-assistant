package com.dayflow.app.data.local

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Local copies of the database, taken before Room sees a file of another schema version. */
object DatabaseBackup {
    const val DIR_NAME = "db-backups"

    /**
     * Copies [dbFile] and its journals to `backupRoot/v<old>-<millis>/` when its version differs
     * from [targetVersion] (upgrade or downgrade). Throws if the copy fails: no copy, no migration.
     */
    fun beforeVersionChange(
        dbFile: File,
        backupRoot: File,
        targetVersion: Int,
        readVersion: (File) -> Int? = ::userVersion
    ) {
        if (!dbFile.exists()) return
        val version = readVersion(dbFile) // null = unreadable, still worth keeping
        if (version == 0 || version == targetVersion) return

        val sources = listOf("", "-wal", "-journal").map { File(dbFile.path + it) }.filter { it.exists() }
        val prefix = "v${version ?: "unknown"}-"
        // A crash loop must not fill the disk with identical copies.
        val alreadySaved = backupRoot.listFiles().orEmpty().any { dir ->
            dir.name.startsWith(prefix) &&
                dir.list()?.toSet() == sources.map { it.name }.toSet() &&
                sources.all { File(dir, it.name).readBytes().contentEquals(it.readBytes()) }
        }
        if (alreadySaved) return

        // Copy first, rename last: a half-written copy never looks complete.
        val tmp = File(backupRoot, "tmp")
        tmp.deleteRecursively()
        if (!tmp.mkdirs()) throw IOException("Cannot create $tmp")
        sources.forEach { source ->
            FileOutputStream(File(tmp, source.name)).use { out ->
                source.inputStream().use { it.copyTo(out) }
                out.fd.sync()
            }
        }
        val target = File(backupRoot, prefix + System.currentTimeMillis())
        if (!tmp.renameTo(target)) throw IOException("Cannot rename $tmp to $target")
    }

    private fun userVersion(file: File): Int? = runCatching {
        SQLiteDatabase.openDatabase(
            file.path,
            null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            // The default handler deletes a file it considers corrupt.
            { }
        ).use { it.version }
    }.getOrNull()
}
