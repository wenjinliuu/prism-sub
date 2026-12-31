package com.prismsub.app

import android.app.Application
import com.prismsub.app.data.ModelDownloadManager
import com.prismsub.app.data.SettingsRepository
import com.prismsub.app.service.SubtitlePipelineCoordinator

class PrismSubApp : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var downloadManager: ModelDownloadManager
        private set
    lateinit var coordinator: SubtitlePipelineCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        downloadManager = ModelDownloadManager(this)
        coordinator = SubtitlePipelineCoordinator()
    }
}
