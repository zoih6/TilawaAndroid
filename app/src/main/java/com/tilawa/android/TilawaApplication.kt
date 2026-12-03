package com.tilawa.android

import android.app.Application
import com.tilawa.android.data.QuranRepository
import com.tilawa.android.data.SettingsRepository
import com.tilawa.android.engine.ModelAssetManager

class TilawaApplication : Application() {
    lateinit var quranRepository: QuranRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var modelAssetManager: ModelAssetManager
        private set

    override fun onCreate() {
        super.onCreate()
        quranRepository = QuranRepository(this)
        settingsRepository = SettingsRepository(this)
        modelAssetManager = ModelAssetManager(this)
    }
}
