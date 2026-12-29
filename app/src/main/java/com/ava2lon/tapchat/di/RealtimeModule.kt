package com.ava2lon.tapchat.di
import com.ava2lon.tapchat.data.remote.RealtimeSubscriptionManager
import com.ava2lon.tapchat.data.remote.SupabaseRealtimeManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
abstract class RealtimeBindingsModule {
    @Binds @Singleton
    abstract fun bindRealtimeManager(implementation: SupabaseRealtimeManager): RealtimeSubscriptionManager
}

@Module
@InstallIn(SingletonComponent::class)
object RealtimeCoroutineModule {
    @Provides @Singleton @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
