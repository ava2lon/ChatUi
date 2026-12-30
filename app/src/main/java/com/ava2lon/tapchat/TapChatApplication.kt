package com.ava2lon.tapchat
import android.app.Application
import com.ava2lon.tapchat.BuildConfig
import com.ava2lon.tapchat.calling.notifications.PushTokenRegistrationCoordinator
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.ava2lon.tapchat.data.remote.RealtimeSessionCoordinator
import com.ava2lon.tapchat.data.remote.MediaAccountSessionCoordinator
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TapChatApplication : Application() {
    @Inject lateinit var realtimeSessionCoordinator: RealtimeSessionCoordinator
    @Inject lateinit var mediaAccountSessionCoordinator: MediaAccountSessionCoordinator
    @Inject lateinit var pushTokenRegistrationCoordinator: PushTokenRegistrationCoordinator
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.FIREBASE_CONFIGURED && FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                    .build()
            )
        }
        realtimeSessionCoordinator.start()
        mediaAccountSessionCoordinator.start()
        pushTokenRegistrationCoordinator.refresh()
    }
}
