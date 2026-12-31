package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory

// Host tests exercise the same schema and transactions without Android native libraries.
internal fun WealthStore(app: Application) =
    WealthStore(wealthHelper(app, "wealth.db", FrameworkSQLiteOpenHelperFactory()), Unit)
