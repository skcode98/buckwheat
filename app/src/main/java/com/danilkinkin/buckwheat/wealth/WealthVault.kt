package com.danilkinkin.buckwheat.wealth

import android.app.Application
import android.database.Cursor
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.danilkinkin.buckwheat.data.db.DatabaseKeyManager
import com.danilkinkin.buckwheat.data.db.DatabaseKeyProvider
import com.danilkinkin.buckwheat.data.db.DatabaseKeyResult
import com.danilkinkin.buckwheat.data.db.WrappedDatabaseKey
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

private const val LIVE = "wealth.db"
private const val STAGE = "wealth.migrating"
private val tables = listOf("entries", "closed", "checkpoints", "snapshots", "automation", "sqlite_sequence")

internal fun wealthKeys(alias: String) = DatabaseKeyManager(DatabaseKeyProvider {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (store.containsAlias(alias)) store.getKey(alias, null) as? SecretKey
    else KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        generateKey()
    }
})

internal fun wealthHelper(app: Application, name: String, factory: SupportSQLiteOpenHelper.Factory) =
    factory.create(SupportSQLiteOpenHelper.Configuration.builder(app).name(name).callback(WealthSchema).build())

private fun Cursor.value(i: Int): Any? = when (getType(i)) {
    Cursor.FIELD_TYPE_INTEGER -> getLong(i)
    Cursor.FIELD_TYPE_STRING -> getString(i)
    Cursor.FIELD_TYPE_NULL -> null
    else -> error("Invalid Wealth column")
}

private fun SupportSQLiteDatabase.verify() {
    query("PRAGMA integrity_check").use { check(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext()) }
}

// Never publish a partial copy. Preserve deleted IDs in sqlite_sequence for carried series.
internal fun migrateWealth(app: Application, factory: SupportSQLiteOpenHelper.Factory) {
    check(app.getDatabasePath(LIVE).isFile)
    wealthHelper(app, LIVE, FrameworkSQLiteOpenHelperFactory()).use { legacy ->
        val source = legacy.writableDatabase
        source.verify()
        app.deleteDatabase(STAGE)
        check(!app.getDatabasePath(STAGE).exists())
        wealthHelper(app, STAGE, factory).use { target ->
            val db = target.writableDatabase
            db.beginTransaction()
            try {
                for (table in tables) {
                    if (table == "sqlite_sequence") db.execSQL("DELETE FROM sqlite_sequence")
                    source.query("SELECT * FROM $table ORDER BY rowid").use { c ->
                        val fields = c.columnNames.joinToString { "\"${it.replace("\"", "\"\"")}\"" }
                        val params = c.columnNames.joinToString { "?" }
                        db.compileStatement("INSERT INTO $table ($fields) VALUES ($params)").use { stmt ->
                            while (c.moveToNext()) {
                                for (i in 0 until c.columnCount) when (val v = c.value(i)) {
                                    null -> stmt.bindNull(i + 1)
                                    is Long -> stmt.bindLong(i + 1, v)
                                    is String -> stmt.bindString(i + 1, v)
                                }
                                stmt.executeInsert()
                            }
                        }
                    }
                }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        wealthHelper(app, STAGE, factory).use { reopened ->
            val copy = reopened.readableDatabase
            copy.verify()
            for (table in tables) {
                val sql = "SELECT * FROM $table ORDER BY rowid"
                source.query(sql).use { a ->
                    copy.query(sql).use { b ->
                        check(a.columnNames.contentEquals(b.columnNames))
                        while (a.moveToNext()) {
                            check(b.moveToNext())
                            for (i in 0 until a.columnCount) check(a.value(i) == b.value(i))
                        }
                        check(!b.moveToNext())
                    }
                }
            }
        }
    }
    publishWealth(app.getDatabasePath(STAGE), app.getDatabasePath(LIVE))
}

@Synchronized
internal fun <T> withWealth(app: Application, block: (WealthStore) -> T): T {
    try { System.loadLibrary("sqlcipher") } catch (e: LinkageError) { throw IllegalStateException(e) }
    val file = app.getDatabasePath(LIVE)
    val plain = isLegacyWealth(file, app.getDatabasePath(STAGE))
    val prefs = app.getSharedPreferences("wealth-vault", 0)
    val manager = wealthKeys("wealth-v1")
    val wrapped = if (prefs.contains("key")) {
        val parts = requireNotNull(prefs.getString("key", null)).split(':')
        check(parts.size == 3)
        WrappedDatabaseKey(parts[0], parts[1], parts[2])
    } else {
        check(!file.exists() || plain)
        requireNotNull(manager.createWrappedKey()).also {
            check(prefs.edit().putString("key", "${it.ivHex}:${it.wrappedHex}:${it.keyCheckHex}").commit())
        }
    }
    val key = (manager.unwrapKey(wrapped) as DatabaseKeyResult.Available).passphrase
    try {
        val factory = SupportOpenHelperFactory(key)
        if (plain) migrateWealth(app, factory)
        return WealthStore(wealthHelper(app, LIVE, factory), Unit).use(block)
    } finally { key.fill(0) }
}
