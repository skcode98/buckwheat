package com.danilkinkin.buckwheat.wealth

import android.app.Application
import android.content.ContentValues
import androidx.sqlite.db.SupportSQLiteDatabase as SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.lifecycle.AndroidViewModel
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class Book(
    val rows: List<Entry> = emptyList(),
    val closed: Set<YearMonth> = emptySet(),
    val busy: Boolean = true,
    val failed: Boolean = false,
    val revision: Int = 0,
    val history: List<Checkpoint> = emptyList(),
    val archiveStatus: Boolean? = null,
    val automatic: Boolean = false
)

internal object WealthSchema : SupportSQLiteOpenHelper.Callback(4) {
    override fun onCorruption(db: SQLiteDatabase) {
        error("Cannot open Wealth database")
    }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE entries (
            id INTEGER PRIMARY KEY AUTOINCREMENT, origin INTEGER NOT NULL, period TEXT NOT NULL, kind TEXT NOT NULL,
            title TEXT NOT NULL, owner TEXT NOT NULL, planned INTEGER NOT NULL,
            actual INTEGER NOT NULL, balance INTEGER NOT NULL, basis INTEGER NOT NULL,
            day INTEGER NOT NULL, deadline TEXT, months INTEGER NOT NULL)""")
        db.execSQL("CREATE INDEX monthly ON entries(period)")
        db.execSQL("CREATE TABLE closed (period TEXT PRIMARY KEY)")
        addLinks(db)
        db.execSQL("ALTER TABLE entries ADD COLUMN statement_day INTEGER NOT NULL DEFAULT 0")
        db.createHistory()
        db.execSQL("CREATE TABLE automation (enabled INTEGER PRIMARY KEY)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) addLinks(db)
        if (oldVersion < 3) db.createHistory()
        if (oldVersion < 4) {
            db.execSQL("CREATE TABLE automation (enabled INTEGER PRIMARY KEY)")
            db.execSQL("ALTER TABLE entries ADD COLUMN statement_day INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE snapshots ADD COLUMN statement_day INTEGER NOT NULL DEFAULT 0")
        }
    }

    private fun addLinks(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN account INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE entries ADD COLUMN destination INTEGER NOT NULL DEFAULT 0")
    }

}

internal class WealthStore(private val helper: SupportSQLiteOpenHelper, private val adapter: Unit) : java.io.Closeable {
    override fun close() = helper.close()

    fun current(): Book = read(helper.readableDatabase)

    private fun read(db: SQLiteDatabase): Book {
        val rows = buildList {
            db.query("""SELECT id,period,kind,title,owner,planned,actual,balance,basis,day,deadline,months,origin,account,destination
                ,statement_day FROM entries ORDER BY period,id""").use { c ->
                while (c.moveToNext()) add(Entry(
                    YearMonth.parse(c.getString(1)), Group.valueOf(c.getString(2)), c.getLong(0),
                    c.getString(3), c.getString(4), c.getLong(5), c.getLong(6), c.getLong(7),
                    c.getLong(8), c.getInt(9), c.getString(10)?.let(LocalDate::parse), c.getInt(11), c.getLong(12),
                    c.getLong(13), c.getLong(14), c.getInt(15)
                ))
            }
        }
        val closed = buildSet {
            db.query("SELECT period FROM closed").use { c ->
                while (c.moveToNext()) add(YearMonth.parse(c.getString(0)))
            }
        }
        val automatic = db.query("SELECT enabled FROM automation").use { it.moveToFirst() }
        return Book(rows, closed, busy = false, history = db.history(), automatic = automatic)
    }

    private fun SQLiteDatabase.save(row: Entry, importing: Boolean = false) {
        require(row.validStatement())
        val values = ContentValues().apply {
            if (importing) put("id", row.id)
            put("origin", row.origin)
            put("period", row.month.toString())
            put("kind", row.group.name)
            put("title", row.name)
            put("owner", row.owner)
            put("planned", row.plan)
            put("actual", row.actual)
            put("balance", row.balance)
            put("basis", row.basis)
            put("day", row.day)
            put("deadline", row.end?.toString())
            put("months", row.months)
            put("account", row.account)
            put("destination", row.destination)
            put("statement_day", row.statementDay)
        }
        if (importing || row.id == 0L) check(insert("entries", 2, values) > 0)
        else check(update("entries", 2, values, "id=? AND period=?", arrayOf(row.id.toString(), row.month.toString())) == 1)
    }

    fun importEmpty(archive: Book): Book = helper.writableDatabase.run {
        archive.validateArchive()
        beginTransaction()
        try {
            val before = read(this)
            check(before.rows.isEmpty() && before.closed.isEmpty() && before.history.isEmpty())
            archive.rows.forEach { save(it, importing = true) }
            archive.closed.forEach { execSQL("INSERT INTO closed VALUES (?)", arrayOf(it.toString())) }
            val result = read(this)
            setTransactionSuccessful()
            result
        } finally {
            endTransaction()
        }
    }

    fun transact(change: Change?, today: YearMonth = YearMonth.now()): Book = helper.writableDatabase.run {
        beginTransaction()
        try {
            val before = read(this)
            if (change is Change.Automation) {
                if (change.enabled) execSQL("INSERT OR IGNORE INTO automation VALUES (1)")
                else execSQL("DELETE FROM automation")
                setTransactionSuccessful()
                return@run before.copy(automatic = change.enabled)
            }
            // First open only. Never recreate a month the user deliberately emptied or undid.
            if (change == null && before.automatic && today !in before.closed &&
                before.rows.none { it.month == today } && before.history.none { it.month == today }) {
                val selected = recurring(before.rows.filter { it.month == today.minusMonths(1) }, today)
                if (selected.isNotEmpty()) {
                    checkpoint(Change.Copy(today))
                    carryLinked(selected, emptyList()).forEach { save(it) }
                    val prepared = read(this)
                    setTransactionSuccessful()
                    return@run prepared
                }
            }
            if (change != null) {
                val month = change.month
                val key = arrayOf(month.toString())
                val rows = before.rows.filter { it.month == month }
                val accounts = rows.filter { it.group == Group.ACCOUNT }
                check(month !in before.closed || change is Change.Reopen)
                if (change !is Change.Close && change !is Change.Reopen) checkpoint(change)
                when (change) {
                    is Change.Automation -> error("Handled before monthly changes")
                    is Change.Backup -> Unit
                    is Change.Restore -> {
                        check(before.history.any { it.month == month && it.id == change.id })
                        restore(change)
                    }
                    is Change.Save -> {
                        val row = change.row
                        val old = if (row.id == 0L) null else rows.single { it.id == row.id }
                        check(row.origin == (old?.origin ?: 0L) && (old == null || old.group == row.group))
                        check(row.validLinks(accounts.map { it.series }.toSet()))
                        balanceChanges(accounts, old, row).forEach { save(it) }
                        save(row)
                    }
                    is Change.Remove -> {
                        val old = rows.single { it.id == change.row.id }
                        check(old.group != Group.ACCOUNT || rows.none { it.references(old.series) })
                        balanceChanges(accounts, old, null).forEach { save(it) }
                        check(delete("entries", "id=? AND period=?", arrayOf(old.id.toString(), key.first())) == 1)
                    }
                    is Change.Close -> {
                        if (change.prepareNext) {
                            val next = month.plusMonths(1)
                            check(next !in before.closed && before.rows.none { it.month == next })
                            val selected = recurring(rows, next)
                            check(selected.isNotEmpty())
                            checkpoint(Change.Copy(next))
                            carryLinked(selected, emptyList()).forEach { save(it) }
                            pruneHistory(next)
                        }
                        execSQL("INSERT INTO closed VALUES (?)", key)
                    }
                    is Change.Reopen -> delete("closed", "period=?", key)
                    is Change.Carry -> {
                        val selected = carryOptions(before.rows, month).filter { it.id in change.ids }
                        check(selected.isNotEmpty() && selected.size == change.ids.size)
                        carryLinked(selected, rows).forEach { save(it) }
                    }
                    is Change.Copy -> {
                        check(before.rows.none { it.month == month })
                        carryLinked(carryOptions(before.rows, month), rows).forEach { save(it) }
                    }
                }
                pruneHistory(month)
            }
            val result = if (change == null) before else read(this)
            if (change != null) {
                val rows = result.rows.filter { it.month == change.month }
                val keys = rows.filter { it.group == Group.ACCOUNT }.map { it.series }.toSet()
                check(rows.distinctBy { it.series }.size == rows.size && rows.all { it.validLinks(keys) })
            }
            setTransactionSuccessful()
            result
        } finally {
            endTransaction()
        }
    }
}

internal sealed class Change(val month: YearMonth) {
    class Automation(month: YearMonth, val enabled: Boolean) : Change(month)
    class Backup(month: YearMonth) : Change(month)
    class Restore(month: YearMonth, val id: Long) : Change(month)
    class Save(val row: Entry) : Change(row.month)
    class Remove(val row: Entry) : Change(row.month)
    class Copy(month: YearMonth) : Change(month)
    class Carry(month: YearMonth, val ids: Set<Long>) : Change(month)
    class Close(month: YearMonth, val prepareNext: Boolean = false) : Change(month)
    class Reopen(month: YearMonth) : Change(month)
}

internal class WealthModel(app: Application) : AndroidViewModel(app) {
    // Retain only in memory across rotation. Never write passwords to saved instance state.
    val pendingArchive = mutableStateOf<ArchiveDraft?>(null)
    private val current = MutableStateFlow(Book(busy = false))
    val book = current.asStateFlow()
    private val storageDispatcher = Dispatchers.IO

    init { applyChange(null) }

    fun archive(file: ArchiveFile, password: String) {
        val old = current.value
        if (old.busy) return
        current.value = old.copy(busy = true, archiveStatus = null)
        viewModelScope.launch {
            try {
                val result = withContext(storageDispatcher) {
                    val app = getApplication<Application>()
                    val resolver = app.contentResolver
                    require(file.uri.scheme == "content")
                    if (file.importing) {
                        val bytes = requireNotNull(resolver.openInputStream(file.uri)).use { it.readArchive() }
                        val archive = decodeWealth(bytes, password)
                        withWealth(app) { it.importEmpty(archive) }
                    } else {
                        val bytes = encodeWealth(old, password)
                        requireNotNull(resolver.openOutputStream(file.uri, "wt")).use { it.write(bytes) }
                        old
                    }
                }
                current.value = result.copy(revision = old.revision + 1, archiveStatus = true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                current.value = old.copy(archiveStatus = false)
            }
        }
    }

    fun applyChange(change: Change?) {
        val old = current.value
        if (old.busy) return
        current.value = old.copy(busy = true, failed = false)
        viewModelScope.launch {
            try {
                val result = withContext(storageDispatcher) {
                    withWealth(getApplication()) { it.transact(change) }
                }
                current.value = result.copy(revision = old.revision + 1)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                current.value = old.copy(failed = true)
            }
        }
    }
}
