package com.riverbank.money

import android.app.Application
import com.riverbank.money.data.AppDatabase

class RiverbankApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
}
