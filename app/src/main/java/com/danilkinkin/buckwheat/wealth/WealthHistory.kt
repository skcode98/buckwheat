package com.danilkinkin.buckwheat.wealth

import androidx.sqlite.db.SupportSQLiteDatabase as SQLiteDatabase
import java.time.YearMonth

internal data class Checkpoint(
    val id: Long, val month: YearMonth, val timestamp: Long, val backup: Boolean, val count: Int
)

internal fun SQLiteDatabase.createHistory() {
    execSQL("""CREATE TABLE checkpoints (id INTEGER PRIMARY KEY AUTOINCREMENT,
        period TEXT NOT NULL, created INTEGER NOT NULL, backup INTEGER NOT NULL, size INTEGER NOT NULL)""")
    execSQL("CREATE TABLE snapshots AS SELECT 0 AS checkpoint, * FROM entries WHERE 0")
    execSQL("CREATE INDEX snapshot_key ON snapshots(checkpoint)")
}

internal fun SQLiteDatabase.history() = buildList {
    query("SELECT id,period,created,backup,size FROM checkpoints ORDER BY id DESC").use { c ->
        while (c.moveToNext()) add(Checkpoint(c.getLong(0), YearMonth.parse(c.getString(1)),
            c.getLong(2), c.getInt(3) == 1, c.getInt(4)))
    }
}

// Snapshot the whole month inside the write transaction so both sides of a transfer move together.
internal fun SQLiteDatabase.checkpoint(change: Change) {
    val month = change.month.toString()
    execSQL("""INSERT INTO checkpoints(period,created,backup,size)
        SELECT ?,?,?,COUNT(*) FROM entries WHERE period=?""",
        arrayOf<Any>(month, System.currentTimeMillis(), if (change is Change.Backup) 1 else 0, month))
    execSQL("INSERT INTO snapshots SELECT (SELECT MAX(id) FROM checkpoints), * FROM entries WHERE period=?",
        arrayOf(month))
}

internal fun SQLiteDatabase.restore(change: Change.Restore) {
    val month = change.month.toString()
    val saved = history().single { it.id == change.id && it.month == change.month }
    delete("entries", "period=?", arrayOf(month))
    execSQL("""INSERT INTO entries SELECT id,origin,period,kind,title,owner,planned,actual,
        balance,basis,day,deadline,months,account,destination,statement_day FROM snapshots WHERE checkpoint=? AND period=?""",
        arrayOf<Any>(change.id, month))
    query("SELECT COUNT(*) FROM entries WHERE period=?", arrayOf(month)).use {
        check(it.moveToFirst() && it.getInt(0) == saved.count)
    }
}

internal fun SQLiteDatabase.pruneHistory(month: YearMonth) {
    val saved = history().filter { it.month == month }
    val expired = saved.filter { it.backup }.drop(1) + saved.filterNot { it.backup }.drop(5)
    expired.forEach {
        val key = arrayOf(it.id.toString())
        delete("snapshots", "checkpoint=?", key)
        delete("checkpoints", "id=?", key)
    }
}
