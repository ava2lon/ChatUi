package com.ava2lon.tapchat.di

import com.ava2lon.tapchat.data.remote.AuthRemoteDataSource
import com.ava2lon.tapchat.data.remote.SupabaseAuthRemoteDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthRemoteModule {
    @Binds @Singleton
    abstract fun bindAuthRemoteDataSource(implementation: SupabaseAuthRemoteDataSource): AuthRemoteDataSource
}
