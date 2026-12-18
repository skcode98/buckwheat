package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    // Fresh installs are created directly at the latest schema version, so no migration
    // runs and the default account would never be seeded (upgrades get it from
    // AutoMigration19to20). Seed "Cash" on create.
    internal val accountSeedCallback = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "INSERT INTO `accounts` (`name`, `type`, `currency_code`, `initial_balance`, `archived`, `created_at`) " +
                    "VALUES ('Cash', 'CASH', '', '0', 0, CAST(strftime('%s', 'now') AS INTEGER) * 1000)"
            )
        }
    }

    @Singleton
    @Provides
    fun provideYourDatabase(
        @ApplicationContext app: Context
    ): DatabaseModule = Room.databaseBuilder(
        app.applicationContext,
        DatabaseModule::class.java,
        "buckwheat-db",
    )
        // No fallbackToDestructiveMigration: manual (4->16, 18->19) + auto (1->4, 7->8, 16->18)
        // migrations cover every version step, so a mismatch must fail loudly instead
        // of silently wiping user data.
        .addMigrations(*DatabaseModule.MANUAL_MIGRATIONS)
        .addCallback(accountSeedCallback)
        .build()

    @Singleton
    @Provides
    fun provideTransactionDao(db: DatabaseModule) = db.transactionDao()

    @Singleton
    @Provides
    fun provideSavedTagDao(db: DatabaseModule) = db.savedTagDao()

    @Singleton
    @Provides
    fun provideSavedCategoryDao(db: DatabaseModule) = db.savedCategoryDao()

    @Singleton
    @Provides
    fun provideBudgetPeriodDao(db: DatabaseModule) = db.budgetPeriodDao()

    @Singleton
    @Provides
    fun provideRecurringDao(db: DatabaseModule) = db.recurringDao()

    @Singleton
    @Provides
    fun provideSavingsGoalDao(db: DatabaseModule) = db.savingsGoalDao()

    @Singleton
    @Provides
    fun provideAgentConversationDao(db: DatabaseModule) = db.agentConversationDao()

    @Singleton
    @Provides
    fun provideAgentMessageDao(db: DatabaseModule) = db.agentMessageDao()

    @Singleton
    @Provides
    fun provideAgentArtifactDao(db: DatabaseModule) = db.agentArtifactDao()

    @Singleton
    @Provides
    fun providePendingCaptureDao(db: DatabaseModule) = db.pendingCaptureDao()

    @Singleton
    @Provides
    fun provideAccountDao(db: DatabaseModule) = db.accountDao()

    @Singleton
    @Provides
    fun provideBillDetailDao(db: DatabaseModule) = db.billDetailDao()

    @Singleton
    @Provides
    fun provideBillItemDao(db: DatabaseModule) = db.billItemDao()
}