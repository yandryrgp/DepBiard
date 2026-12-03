package com.example

import android.app.Application
import com.example.data.remote.DeptBoardMessagingService
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class DeptBoardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DeptBoardMessagingService.asegurarCanalNotificaciones(this)
    }
}
