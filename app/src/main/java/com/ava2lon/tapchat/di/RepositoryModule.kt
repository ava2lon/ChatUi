package com.ava2lon.tapchat.di
import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.data.local.MessageLocalDataSource
import com.ava2lon.tapchat.data.remote.ConversationRemoteDataSource
import com.ava2lon.tapchat.data.remote.MessageRemoteDataSource
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.data.remote.SupabaseConversationRemoteDataSource
import com.ava2lon.tapchat.data.remote.SupabaseMessagingRemoteDataSource
import com.ava2lon.tapchat.data.repository.ConversationRepositoryImpl
import com.ava2lon.tapchat.data.repository.MessageRepositoryImpl
import com.ava2lon.tapchat.data.sync.MessageSyncScheduler
import com.ava2lon.tapchat.database.ConversationDao
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.database.MessageOutboxDao
import com.ava2lon.tapchat.database.TapChatDatabase
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.security.session.SessionSecurityCoordinator
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import com.ava2lon.tapchat.domain.usecase.GetConversations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
@Module @InstallIn(SingletonComponent::class)
object RepositoryModule {
 @Provides @Singleton fun provideConversationLocalDataSource(db:TapChatDatabase)=ConversationLocalDataSource(db)
 @Provides @Singleton fun provideConversationRemoteDataSource(p:SupabaseClientProvider):ConversationRemoteDataSource=SupabaseConversationRemoteDataSource(p)
 @Provides @Singleton fun provideConversationRepository(l:ConversationLocalDataSource,r:ConversationRemoteDataSource,a:AuthRepository):ConversationRepository=ConversationRepositoryImpl(l,r,a)
 @Provides @Singleton fun provideMessageLocalDataSource(m:MessageDao,o:MessageOutboxDao)=MessageLocalDataSource(m,o)
 @Provides @Singleton fun provideMessageRemoteDataSource(p:SupabaseClientProvider):MessageRemoteDataSource=SupabaseMessagingRemoteDataSource(p)
 @Provides @Singleton fun provideMessageRepository(l:MessageLocalDataSource,r:MessageRemoteDataSource,p:SupabaseClientProvider,s:MessageSyncScheduler,m:MediaRepository,g:SessionSecurityCoordinator,a:AuthRepository,cl:ConversationLocalDataSource,cr:ConversationRemoteDataSource):MessageRepository=MessageRepositoryImpl(l,r,p,s,m,g,a,cl,cr)
 @Provides @Singleton fun provideGetConversations(r:ConversationRepository)=GetConversations(r)
}
