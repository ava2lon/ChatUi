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
            UserProfile(user_id = userId, display_name = "Test profile")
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
        assertThat(database.userProfileDao().getById(userId)?.display_name).isEqualTo("Test profile")
    }
}
