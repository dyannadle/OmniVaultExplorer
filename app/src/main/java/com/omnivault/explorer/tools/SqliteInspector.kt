package com.omnivault.explorer.tools

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale

data class SqliteTableInfo(
    val name: String,
    val rowCount: Long
)

data class SqliteQueryResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val truncated: Boolean
)

/**
 * Read-only SQLite database inspector for .db / .sqlite / .sqlite3 files.
 * Strictly blocks mutating SQL keywords (DROP/DELETE/UPDATE/INSERT/ALTER/PRAGMA write).
 */
object SqliteInspector {

    private val BLOCKED_SQL_RX = Regex(
        "\\b(INSERT|UPDATE|DELETE|DROP|ALTER|CREATE|REPLACE|VACUUM|ATTACH|DETACH|REINDEX)\\b",
        RegexOption.IGNORE_CASE
    )

    fun isSqliteFile(name: String): Boolean {
        val low = name.lowercase(Locale.ROOT)
        return low.endsWith(".db") || low.endsWith(".sqlite") || low.endsWith(".sqlite3")
    }

    fun isSafeReadOnlyQuery(sql: String): Boolean {
        val trimmed = sql.trim().trimEnd(';').trim()
        if (trimmed.isEmpty()) return false
        val low = trimmed.lowercase(Locale.ROOT)
        if (!low.startsWith("select ") && !low.startsWith("pragma table_info(") && !low.startsWith("with ")) return false
        if (trimmed.contains(';')) return false
        return !BLOCKED_SQL_RX.containsMatchIn(trimmed)
    }

    fun listTables(dbFile: File): Result<List<SqliteTableInfo>> = runCatching {
        openReadOnly(dbFile).use { db ->
            val tables = mutableListOf<SqliteTableInfo>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null).use { cur ->
                while (cur.moveToNext()) {
                    val name = cur.getString(0)
                    val safeName = name.replace("\"", "\"\"")
                    val count = runCatching {
                        db.rawQuery("SELECT COUNT(*) FROM \"$safeName\"", null).use { cc ->
                            if (cc.moveToFirst()) cc.getLong(0) else 0L
                        }
                    }.getOrDefault(-1L)
                    tables.add(SqliteTableInfo(name, count))
                }
            }
            tables
        }
    }

    fun runQuery(dbFile: File, sql: String, maxRows: Int = 150): Result<SqliteQueryResult> = runCatching {
        require(isSafeReadOnlyQuery(sql)) { "Only single read-only SELECT / PRAGMA table_info queries are allowed" }
        openReadOnly(dbFile).use { db ->
            db.rawQuery(sql.trim().trimEnd(';'), null).use { cur ->
                val cols = cur.columnNames.toList()
                val rows = mutableListOf<List<String>>()
                var truncated = false
                while (cur.moveToNext()) {
                    if (rows.size >= maxRows) {
                        truncated = true
                        break
                    }
                    val row = cols.indices.map { i ->
                        when (cur.getType(i)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> "NULL"
                            android.database.Cursor.FIELD_TYPE_BLOB -> "<BLOB ${cur.getBlob(i)?.size ?: 0}B>"
                            else -> runCatching { cur.getString(i).orEmpty() }.getOrDefault("<err>")
                        }
                    }
                    rows.add(row)
                }
                SqliteQueryResult(cols, rows, truncated)
            }
        }
    }

    fun queryToCsv(res: SqliteQueryResult): String {
        fun esc(s: String): String {
            val e = s.replace("\"", "\"\"")
            return if (e.contains(',') || e.contains('"') || e.contains('\n')) "\"$e\"" else e
        }
        val sb = StringBuilder()
        sb.append(res.columns.joinToString(",") { esc(it) }).append('\n')
        res.rows.forEach { r -> sb.append(r.joinToString(",") { esc(it) }).append('\n') }
        return sb.toString()
    }

    private fun openReadOnly(dbFile: File): SQLiteDatabase {
        require(dbFile.exists() && dbFile.isFile) { "Database file not found" }
        return SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        )
    }
}
