package com.ava2lon.tapchat.di

import com.ava2lon.tapchat.media.data.processing.AndroidMediaProcessingRepository
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.data.remote.SupabaseMediaRemoteDataSource
import com.ava2lon.tapchat.media.data.repository.MediaRepositoryImpl
import com.ava2lon.tapchat.media.data.upload.MediaUploadRepositoryImpl
import com.ava2lon.tapchat.media.data.download.MediaDownloadRepositoryImpl
import com.ava2lon.tapchat.media.data.playback.MediaPlaybackRepositoryImpl
import com.ava2lon.tapchat.media.data.recording.VoiceRecordingRepositoryImpl
import com.ava2lon.tapchat.media.domain.repository.MediaProcessingRepository
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import com.ava2lon.tapchat.media.domain.repository.MediaUploadRepository
import com.ava2lon.tapchat.media.domain.repository.MediaDownloadRepository
import com.ava2lon.tapchat.media.domain.repository.MediaPlaybackRepository
import com.ava2lon.tapchat.media.domain.repository.VoiceRecordingRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaModule {
    @Binds
    @Singleton
    abstract fun bindMediaProcessingRepository(
        implementation: AndroidMediaProcessingRepository
    ): MediaProcessingRepository

    @Binds
    @Singleton
    abstract fun bindMediaRemoteDataSource(
        implementation: SupabaseMediaRemoteDataSource
    ): MediaRemoteDataSource

    @Binds
    @Singleton
    abstract fun bindMediaUploadRepository(implementation: MediaUploadRepositoryImpl): MediaUploadRepository

    @Binds
    @Singleton
    abstract fun bindMediaDownloadRepository(implementation: MediaDownloadRepositoryImpl): MediaDownloadRepository

    @Binds
    @Singleton
    abstract fun bindMediaPlaybackRepository(implementation: MediaPlaybackRepositoryImpl): MediaPlaybackRepository

    @Binds
    @Singleton
    abstract fun bindVoiceRecordingRepository(implementation: VoiceRecordingRepositoryImpl): VoiceRecordingRepository

    @Binds
    @Singleton
    abstract fun bindMediaRepository(
        implementation: MediaRepositoryImpl
    ): MediaRepository
}
