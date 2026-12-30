package com.ava2lon.tapchat
import android.app.Application
import com.ava2lon.tapchat.data.remote.RealtimeSessionCoordinator
import com.ava2lon.tapchat.data.remote.MediaAccountSessionCoordinator
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TapChatApplication : Application() {
    @Inject lateinit var realtimeSessionCoordinator: RealtimeSessionCoordinator
    @Inject lateinit var mediaAccountSessionCoordinator: MediaAccountSessionCoordinator
    override fun onCreate() {
        super.onCreate()
        realtimeSessionCoordinator.start()
        mediaAccountSessionCoordinator.start()
    }
}
