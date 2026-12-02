package com.serenity.downloader

import android.app.Application
import com.serenity.downloader.data.SerenityDatabase
import com.serenity.downloader.engine.DownloadCoordinator

class SerenityApplication : Application() {
    val database: SerenityDatabase by lazy { SerenityDatabase.getInstance(this) }
    val coordinator: DownloadCoordinator by lazy {
        DownloadCoordinator(applicationContext, database.downloadDao())
    }
}
