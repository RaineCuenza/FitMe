package com.fitme.app

import android.app.Application
import androidx.room.Room
import com.fitme.app.data.local.FitMeDatabase
import com.fitme.app.data.local.SettingsRepository
import com.fitme.app.data.remote.WeatherRepository
import com.fitme.app.data.repository.AuthRepository
import com.fitme.app.data.repository.CatalogRepository
import com.fitme.app.data.repository.OutfitRepository

class FitMeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Delete abandoned captures after process death, even before the account screen opens.
        java.io.File(cacheDir, "style_scans").listFiles()?.forEach { it.delete() }
    }
    val firebase by lazy { com.fitme.app.data.firebase.FirebaseServices(applicationContext) }
    val authRepository: AuthRepository by lazy {
        AuthRepository(
            firebase.auth,
            firebase.firestore,
            com.fitme.app.data.repository.LogoutStore(
                applicationContext,
                com.google.firebase.FirebaseApp.DEFAULT_APP_NAME,
            ),
        )
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(applicationContext, authRepository, firebase.firestore)
    }

    val database: FitMeDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            FitMeDatabase::class.java,
            "fitme_catalog.db",
        ).addMigrations(
            FitMeDatabase.MIGRATION_1_2,
            FitMeDatabase.MIGRATION_2_3,
        ).build()
    }

    val outfitRepository: OutfitRepository by lazy {
        OutfitRepository(database, authRepository)
    }
    val weatherRepository: WeatherRepository by lazy { WeatherRepository() }
    val catalogRepository: CatalogRepository by lazy { CatalogRepository(database) }
}
