package com.danilkinkin.buckwheat.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import java.io.File

/**
 * Wraps the framework SQLite helper factory and recovers from a corrupted database file.
 *
 * On a corruption or lost-key failure the unreadable database (plus `-wal`/`-shm`) is renamed
 * aside, the failure is reported through [onFailure], and a fresh database is opened. A lost
 * key is never deleted: the wrapped key stays in DataStore, so a later keystore recovery can
 * still reach the renamed file. Every other failure (missing migration, unknown) is rethrown:
 * the app must fail loudly rather than hide a schema bug or silently replace data.
 */
class RecoveringOpenHelperFactory(
    private val delegateFactory: SupportSQLiteOpenHelper.Factory,
    private val databaseFile: File,
    private val onFailure: (DatabaseRecoveryInfo) -> Unit,
) : SupportSQLiteOpenHelper.Factory {
    override fun create(
        configuration: SupportSQLiteOpenHelper.Configuration,
    ): SupportSQLiteOpenHelper =
        RecoveringOpenHelper(delegateFactory, configuration, databaseFile, onFailure)
}

private class RecoveringOpenHelper(
    private val factory: SupportSQLiteOpenHelper.Factory,
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val databaseFile: File,
    private val onFailure: (DatabaseRecoveryInfo) -> Unit,
) : SupportSQLiteOpenHelper {
    private var delegate: SupportSQLiteOpenHelper = factory.create(configuration)
    private var recovered = false

    override val databaseName get() = delegate.databaseName

    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        delegate.setWriteAheadLoggingEnabled(enabled)
    }

    @get:Synchronized
    override val writableDatabase: SupportSQLiteDatabase
        get() = open { it.writableDatabase }

    @get:Synchronized
    override val readableDatabase: SupportSQLiteDatabase
        get() = open { it.readableDatabase }

    @Synchronized
    override fun close() {
        delegate.close()
    }

    private fun open(
        block: (SupportSQLiteOpenHelper) -> SupportSQLiteDatabase,
    ): SupportSQLiteDatabase {
        return try {
            block(delegate)
        } catch (failure: RuntimeException) {
            val classification = DatabaseOpenFailureClassifier.classify(failure)
            if (!DatabaseOpenFailureClassifier.isRecoverable(failure) || recovered) {
                throw failure
            }

            recovered = true
            runCatching { delegate.close() }
            val renamed = DatabaseRecovery.renameUnreadable(databaseFile, System.currentTimeMillis())
                ?: throw failure

            onFailure(
                DatabaseRecoveryInfo(
                    failure = classification,
                    unreadableFile = renamed.database.absolutePath,
                )
            )
            delegate = factory.create(configuration)
            block(delegate)
        }
    }
}
