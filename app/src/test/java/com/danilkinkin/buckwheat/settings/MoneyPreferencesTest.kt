package com.danilkinkin.buckwheat.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.moneyFormatDecimalsStoreKey
import com.danilkinkin.buckwheat.di.roundValuesStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MoneyPreferencesTest {
    @Test
    fun roundingAndDecimalsShareOneChoiceWithoutResettingStyle() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SettingsRepository(context)
        try {
            repo.setMoneyFormat(MoneyFormatConfig(style = MoneyAmountStyle.COMPACT, decimals = MoneyDecimals.HIDDEN))
            assertEquals(true, context.settingsDataStore.data.first()[roundValuesStoreKey])
            repo.updateMoneyFormat { it.copy(decimals = MoneyDecimals.SHOWN) }
            assertEquals(false, context.settingsDataStore.data.first()[roundValuesStoreKey])
            assertEquals(MoneyAmountStyle.COMPACT, repo.getMoneyFormat().first().style)
            context.settingsDataStore.edit {
                it[roundValuesStoreKey] = true
                it[moneyFormatDecimalsStoreKey] = MoneyDecimals.SHOWN.name
            }
            assertEquals(MoneyDecimals.SHOWN, repo.getMoneyFormat().first().decimals)
            repo.updateMoneyFormat { it.copy(grouping = MoneyGrouping.INDIAN) }
            assertEquals(false, context.settingsDataStore.data.first()[roundValuesStoreKey])
        } finally {
            repo.setMoneyFormat(MoneyFormatConfig())
            context.settingsDataStore.edit { it.remove(roundValuesStoreKey) }
        }
    }
}
