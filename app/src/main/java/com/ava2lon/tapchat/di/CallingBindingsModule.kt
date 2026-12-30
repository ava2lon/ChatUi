package com.ava2lon.tapchat.di

import com.ava2lon.tapchat.calling.audio.AndroidCallAudioRouteRepository
import com.ava2lon.tapchat.calling.media.AndroidCallMediaRepository
import com.ava2lon.tapchat.calling.media.CallVideoRendererRepository
import com.ava2lon.tapchat.calling.notifications.AndroidCallNotificationRepository
import com.ava2lon.tapchat.calling.telecom.AndroidCallTelecomRepository
import com.ava2lon.tapchat.calling.data.local.CallHistoryRepositoryImpl
import com.ava2lon.tapchat.calling.data.remote.SupabaseCallIceServerRepository
import com.ava2lon.tapchat.calling.data.remote.SupabaseCallRepository
import com.ava2lon.tapchat.calling.data.remote.SupabaseCallSignalingRepository
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRouteRepository
import com.ava2lon.tapchat.calling.domain.repository.CallHistoryRepository
import com.ava2lon.tapchat.calling.domain.repository.CallIceServerRepository
import com.ava2lon.tapchat.calling.domain.repository.CallMediaRepository
import com.ava2lon.tapchat.calling.domain.repository.CallNotificationRepository
import com.ava2lon.tapchat.calling.domain.repository.CallTelecomRepository
import com.ava2lon.tapchat.calling.domain.repository.CallRepository
import com.ava2lon.tapchat.calling.domain.repository.CallSignalingRepository
import com.ava2lon.tapchat.calling.domain.repository.WebRtcRepository
import com.ava2lon.tapchat.calling.webrtc.AndroidCallVideoRendererRepository
import com.ava2lon.tapchat.calling.webrtc.WebRtcRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CallingBindingsModule {
    @Binds
    @Singleton
    abstract fun bindCallIceServerRepository(implementation: SupabaseCallIceServerRepository): CallIceServerRepository

    @Binds
    @Singleton
    abstract fun bindCallRepository(implementation: SupabaseCallRepository): CallRepository

    @Binds
    @Singleton
    abstract fun bindCallAudioRouteRepository(implementation: AndroidCallAudioRouteRepository): CallAudioRouteRepository

    @Binds
    @Singleton
    abstract fun bindCallTelecomRepository(implementation: AndroidCallTelecomRepository): CallTelecomRepository

    @Binds
    @Singleton
    abstract fun bindCallNotificationRepository(implementation: AndroidCallNotificationRepository): CallNotificationRepository

    @Binds
    @Singleton
    abstract fun bindCallMediaRepository(implementation: AndroidCallMediaRepository): CallMediaRepository

    @Binds
    @Singleton
    abstract fun bindCallHistoryRepository(implementation: CallHistoryRepositoryImpl): CallHistoryRepository

    @Binds
    @Singleton
    abstract fun bindCallSignalingRepository(implementation: SupabaseCallSignalingRepository): CallSignalingRepository

    @Binds
    @Singleton
    abstract fun bindWebRtcRepository(implementation: WebRtcRepositoryImpl): WebRtcRepository

    @Binds
    @Singleton
    abstract fun bindCallVideoRendererRepository(implementation: AndroidCallVideoRendererRepository): CallVideoRendererRepository
}
