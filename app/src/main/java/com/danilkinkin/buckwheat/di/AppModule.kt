package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.danilkinkin.buckwheat.data.db.DatabaseRecoveryState
import com.danilkinkin.buckwheat.data.db.RecoveringOpenHelperFactory
import com.danilkinkin.buckwheat.settingsDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    internal const val DATABASE_NAME = "buckwheat-db"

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

    // The app-wide settings store. In production this is the single process-level
    // instance behind Context.settingsDataStore; injecting it keeps consumers like
    // AppLockRepository testable with an isolated store.
    @Singleton
    @Provides
    fun provideSettingsDataStore(
        @ApplicationContext app: Context
    ): DataStore<Preferences> = app.settingsDataStore

    @Singleton
    @Provides
    fun provideYourDatabase(
        @ApplicationContext app: Context
    ): DatabaseModule = Room.databaseBuilder(
        app.applicationContext,
        DatabaseModule::class.java,
        DATABASE_NAME,
    )
        // A corrupted or unreadable file is renamed aside (never deleted) and a fresh DB
        // is opened; the UI offers a backup restore. Missing/broken migrations still fail
        // loudly so real bugs are not hidden.
        .openHelperFactory(
            RecoveringOpenHelperFactory(
                delegateFactory = FrameworkSQLiteOpenHelperFactory(),
                databaseFile = app.getDatabasePath(DATABASE_NAME),
                onFailure = DatabaseRecoveryState::report,
            )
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
    fun provideRuleDao(db: DatabaseModule) = db.ruleDao()

    @Singleton
    @Provides
    fun provideMerchantRuleDao(db: DatabaseModule) = db.merchantRuleDao()

    @Singleton
    @Provides
    fun provideCategoryKeywordRuleDao(db: DatabaseModule) = db.categoryKeywordRuleDao()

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
    fun provideAccountDao(db: DatabaseModule) = db.accountDao()

    @Singleton
    @Provides
    fun provideBillDetailDao(db: DatabaseModule) = db.billDetailDao()

    @Singleton
    @Provides
    fun provideBillItemDao(db: DatabaseModule) = db.billItemDao()

    @Singleton
    @Provides
    fun provideDebtDao(db: DatabaseModule) = db.debtDao()

    @Singleton
    @Provides
    fun provideAssetDao(db: DatabaseModule) = db.assetDao()

    @Singleton
    @Provides
    fun provideSavedTransactionFilterDao(db: DatabaseModule) = db.savedTransactionFilterDao()
}