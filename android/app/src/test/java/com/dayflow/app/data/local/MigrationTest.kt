package com.dayflow.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy

/** Runs the real migrations against the exported schemas, using the `sqlite3` command line tool. */
class MigrationTest {
    @get:Rule
    val folder = TemporaryFolder()

    private data class Column(val name: String, val type: String, val notNull: Boolean, val default: String?, val pk: Boolean)

    private fun schemaFile(version: Int) = File("schemas/com.dayflow.app.data.local.AppDatabase/$version.json")

    private fun entities(version: Int): List<JSONObject> {
        val array = JSONObject(schemaFile(version).readText()).getJSONObject("database").getJSONArray("entities")
        return List(array.length()) { array.getJSONObject(it) }
    }

    private fun columns(entity: JSONObject): List<Column> {
        val keys = entity.getJSONObject("primaryKey").getJSONArray("columnNames")
        val pk = List(keys.length()) { keys.getString(it) }
        val fields = entity.getJSONArray("fields")
        return List(fields.length()) { fields.getJSONObject(it) }.map {
            val name = it.getString("columnName")
            Column(name, it.getString("affinity"), it.optBoolean("notNull"), if (it.has("defaultValue")) it.getString("defaultValue") else null, name in pk)
        }
    }

    private fun sqlite(db: File, sql: String): List<String> {
        val process = runCatching {
            ProcessBuilder("sqlite3", "-bail", "-nullvalue", "NULL", db.path, sql).redirectErrorStream(true).start()
        }.getOrElse { throw AssertionError("These tests need the sqlite3 program on the PATH", it) }
        val output = process.inputStream.bufferedReader().readText()
        assertEquals("sqlite3 failed for: $sql\n$output", 0, process.waitFor())
        return output.lines().filter { it.isNotEmpty() }
    }

    private fun migrate(db: File, from: Int, to: Int) {
        val recorder = Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            check(method.name == "execSQL" && args.size == 1) { "Test double only supports execSQL(sql), not ${method.name}" }
            sqlite(db, args[0] as String)
            null
        } as SupportSQLiteDatabase
        var version = from
        while (version < to) {
            val step = AppDatabase.MIGRATIONS.single { it.startVersion == version }
            step.migrate(recorder)
            version = step.endVersion
        }
    }

    private fun checkMigration(from: Int, to: Int) {
        val db = folder.newFile("$from-$to.db")
        val old = entities(from)
        val rows = old.associate { entity ->
            val table = entity.getString("tableName")
            val columns = columns(entity)
            sqlite(db, entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val values = columns.mapIndexed { i, c -> if (c.type == "INTEGER") "${i + 1}" else "'${c.name} value'" }
            sqlite(db, "INSERT INTO $table (${columns.joinToString { it.name }}) VALUES (${values.joinToString()})")
            val select = "SELECT ${columns.joinToString { it.name }} FROM $table"
            table to (select to sqlite(db, select))
        }

        migrate(db, from, to)

        for (entity in entities(to)) {
            val table = entity.getString("tableName")
            val expected = columns(entity).associateBy { it.name }
            // cid|name|type|notnull|dflt_value|pk
            val actual = sqlite(db, "PRAGMA table_info($table)").map { it.split("|") }.map { row ->
                val wantsDefault = expected[row[1]]?.default != null
                Column(row[1], row[2], row[3] == "1", if (wantsDefault) row[4] else null, row[5] != "0")
            }.associateBy { it.name }
            assertEquals("columns of $table", expected, actual)

            val before = rows[table] ?: continue
            assertEquals("rows of $table", before.second, sqlite(db, before.first))
            val known = columns(old.first { it.getString("tableName") == table }).map { it.name }
            for (added in expected.values.filter { it.name !in known }) {
                assertEquals("$table.${added.name}", listOf(if (added.notNull) "0" else "NULL"), sqlite(db, "SELECT ${added.name} FROM $table"))
            }
        }
    }

    @Test
    fun `every older version migrates to every newer one without losing rows`() {
        for (from in 1 until AppDatabase.VERSION) {
            for (to in from + 1..AppDatabase.VERSION) checkMigration(from, to)
        }
    }

    @Test
    fun `migration chain and schema files cover every version`() {
        assertEquals(
            (1 until AppDatabase.VERSION).map { it to it + 1 },
            AppDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }
        )
        (1..AppDatabase.VERSION).forEach { assertTrue("missing ${schemaFile(it)}", schemaFile(it).isFile) }
    }

    @Test
    fun `database never falls back to dropping tables`() {
        val source = File("src/main/java/com/dayflow/app/data/local/AppDatabase.kt").readText()
        assertFalse(source.contains("fallbackToDestructive"))
    }
}
