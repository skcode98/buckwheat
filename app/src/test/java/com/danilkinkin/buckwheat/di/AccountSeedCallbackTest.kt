package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.entities.AccountType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountSeedCallbackTest {

    @Test
    fun freshDatabaseSeedsDefaultCashAccount() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DatabaseModule::class.java)
            .addCallback(AppModule.accountSeedCallback)
            .allowMainThreadQueries()
            .build()
        try {
            val accounts = runBlocking { db.accountDao().getAllNow() }

            assertEquals(1, accounts.size)
            assertEquals("Cash", accounts[0].name)
            assertEquals(AccountType.CASH, accounts[0].type)
            assertEquals(0, BigDecimal.ZERO.compareTo(accounts[0].initialBalance))
        } finally {
            db.close()
        }
    }
}
