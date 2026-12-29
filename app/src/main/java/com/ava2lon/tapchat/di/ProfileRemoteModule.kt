package com.ava2lon.tapchat.di
import com.ava2lon.tapchat.data.remote.ProfileRemoteDataSource
import com.ava2lon.tapchat.data.remote.SupabaseProfileRemoteDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ProfileRemoteModule {
    @Binds @Singleton
    abstract fun bindProfileRemoteDataSource(implementation: SupabaseProfileRemoteDataSource): ProfileRemoteDataSource
}
