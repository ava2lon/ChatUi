package com.ava2lon.tapchat
import android.app.Application
import com.ava2lon.tapchat.data.remote.RealtimeSessionCoordinator
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TapChatApplication : Application() {
    @Inject lateinit var realtimeSessionCoordinator: RealtimeSessionCoordinator
    override fun onCreate() {
        super.onCreate()
        realtimeSessionCoordinator.start()
    }
}
