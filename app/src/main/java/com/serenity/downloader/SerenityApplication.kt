package com.serenity.downloader

import android.app.Application
import com.serenity.downloader.data.SerenityDatabase
import com.serenity.downloader.data.SerenityPreferences
import com.serenity.downloader.engine.DownloadCoordinator

class SerenityApplication : Application() {
    val database: SerenityDatabase by lazy { SerenityDatabase.getInstance(this) }
    val preferences: SerenityPreferences by lazy { SerenityPreferences(applicationContext) }
    val coordinator: DownloadCoordinator by lazy {
        DownloadCoordinator(applicationContext, database.downloadDao(), preferences)
    }
}
