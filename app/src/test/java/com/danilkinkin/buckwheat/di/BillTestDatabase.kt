package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.room.Room

// Real in-memory DB for tests that construct repositories needing DatabaseModule/BillDetailDao.
fun inMemoryDatabase(context: Context): DatabaseModule =
    Room.inMemoryDatabaseBuilder(context, DatabaseModule::class.java)
        .allowMainThreadQueries()
        .build()
