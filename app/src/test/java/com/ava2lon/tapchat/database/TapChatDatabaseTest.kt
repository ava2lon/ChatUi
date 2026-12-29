package com.ava2lon.tapchat.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TapChatDatabaseTest {
    private lateinit var database: TapChatDatabase

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            TapChatDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun daoOperationsPersistConversationMessageAndRelatedRows() = runBlocking {
        val userId = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        val messageId = UUID.randomUUID()

        database.userProfileDao().insert(
            UserProfile(
                user_id = userId,
                display_name = "Test profile",
                username = "test_profile",
                avatar_path = "$userId/00000000-0000-4000-8000-000000000001.jpg",
                about = "Cached profile",
                is_online = true
            )
        )
        database.conversationDao().insert(
            Conversation(id = conversationId, title = "Test conversation", updatedAt = 10L)
        )
        database.conversationParticipantDao().insertAll(
            listOf(ConversationParticipant(conversation_id = conversationId, user_id = userId))
        )
        database.messageDao().insert(
            Message(
                id = messageId,
                conversation_id = conversationId,
                sender_id = userId,
                direction = "Sent",
                status = "Sent",
                body = "Local database test"
            )
        )
        database.attachmentMetadataDao().insert(
            AttachmentMetadata(
                id = UUID.randomUUID(),
                message_id = messageId,
                file_name = "sample.txt",
                mime_type = "text/plain",
                size_bytes = 12L
            )
        )

        assertThat(database.conversationDao().getAll().first()).hasSize(1)
        assertThat(database.messageDao().getForConversation(conversationId).first()).hasSize(1)
        assertThat(database.conversationParticipantDao().getParticipants(conversationId)).hasSize(1)
        assertThat(database.attachmentMetadataDao().getForMessage(messageId)).hasSize(1)
        val cachedProfile = database.userProfileDao().getById(userId)
        assertThat(cachedProfile?.display_name).isEqualTo("Test profile")
        assertThat(cachedProfile?.username).isEqualTo("test_profile")
        assertThat(cachedProfile?.about).isEqualTo("Cached profile")
        assertThat(cachedProfile?.is_online).isTrue()
        assertThat(database.userProfileDao().observeById(userId).first()?.avatar_path)
            .contains(userId.toString())
    }

    @Test
    fun profileCacheSurvivesDatabaseReopen() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val name = "tapchat-profile-cache-test.db"
        context.deleteDatabase(name)

        val first = Room.databaseBuilder(context, TapChatDatabase::class.java, name)
            .allowMainThreadQueries()
            .build()
        val userId = UUID.randomUUID()
        first.userProfileDao().insert(
            UserProfile(
                user_id = userId,
                display_name = "Offline profile",
                username = "offline_user",
                about = "Saved locally"
            )
        )
        first.close()

        val reopened = Room.databaseBuilder(context, TapChatDatabase::class.java, name)
            .allowMainThreadQueries()
            .build()
        try {
            assertThat(reopened.userProfileDao().getById(userId)?.display_name)
                .isEqualTo("Offline profile")
            assertThat(reopened.userProfileDao().getById(userId)?.username)
                .isEqualTo("offline_user")
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }
}
