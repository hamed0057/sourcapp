package com.sourcvpn.app

import android.app.Application
import com.sourcvpn.app.data.repository.SourcRepository
import com.sourcvpn.app.worker.SubscriptionAutoUpdateWorker

class SourcVpnApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val repo = SourcRepository.getInstance(this)
        val settings = repo.state.value.settings
        SubscriptionAutoUpdateWorker.schedule(
            context = this,
            enabled = settings.autoUpdateEnabled,
            intervalHours = settings.autoUpdateIntervalHours
        )
    }
}
