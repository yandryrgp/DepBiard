package com.example

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.core.SyncManager
import com.example.data.remote.DeptBoardNotificationHelper
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class DeptBoardApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var syncManager: Lazy<SyncManager>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .apply {
                if (::workerFactory.isInitialized) {
                    setWorkerFactory(workerFactory)
                }
            }
            .build()

    override fun onCreate() {
        super.onCreate()
        DeptBoardNotificationHelper.asegurarCanalNotificaciones(this)
        if (::syncManager.isInitialized) {
            syncManager.get().iniciarObservacionAutoSync()
        }
    }
}
