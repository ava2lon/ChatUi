package com.ava2lon.tapchat.datastore

import android.content.Context
import androidx.datastore.preferences.core.stringPreferenceKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): androidx.datastore.core.DataStore<Preferences> {
        return context.createDataStore(name = "tapchat_preferences")
    }

    @Provides
    @Singleton
    fun provideApplicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides
    @Singleton
    fun provideTapChatDataStore(
        @ApplicationContext context: Context,
        scope: CoroutineScope
    ): TapChatDataStore = TapChatDataStore(context, scope)

    @Provides
    @Singleton
    fun provideThemeFlow(dataStore: androidx.datastore.core.DataStore<Preferences>): Flow<String> {
        return dataStore.data.map { prefs ->
            prefs[stringPreferenceKey(PreferenceKeys.THEME)] ?: "system"
        }
    }
}
