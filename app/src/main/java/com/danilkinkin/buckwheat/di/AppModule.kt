package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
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
}