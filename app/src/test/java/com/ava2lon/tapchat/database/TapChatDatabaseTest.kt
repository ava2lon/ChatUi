package com.ava2lon.tapchat.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.data.remote.MyConversationDto
import java.time.Instant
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
    fun daoOperationsPersistConversationMessageAndRelatedRows(): Unit = runBlocking {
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

        assertThat(database.conversationDao().getForAccount(userId).first()).hasSize(1)
        assertThat(database.messageDao().getForConversation(conversationId, userId).first()).hasSize(1)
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
    fun membershipSyncIsAtomicAccountScopedAndRevokesRemovedConversationVisibility(): Unit = runBlocking {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val conversationOne = UUID.randomUUID()
        val conversationTwo = UUID.randomUUID()
        val local = ConversationLocalDataSource(database)

        local.syncActiveMembership(
            accountA,
            listOf(
                MyConversationDto(conversationOne.toString(), "group", "Group One", "2027-01-01T10:00:00Z", 2),
                MyConversationDto(conversationTwo.toString(), "direct", "Person Two", "2027-01-01T11:00:00Z", 0)
            )
        )
        assertThat(database.conversationDao().getForAccount(accountA).first().map { it.id })
            .containsExactly(conversationOne, conversationTwo).inOrder()
        assertThat(database.conversationDao().getForAccount(accountB).first()).isEmpty()

        local.syncActiveMembership(
            accountB,
            listOf(MyConversationDto(conversationTwo.toString(), "direct", "Person Two", "2027-01-01T11:00:00Z", 0))
        )
        assertThat(database.conversationDao().getForAccount(accountB).first().map { it.id })
            .containsExactly(conversationTwo)

        // A's complete refreshed server response no longer includes conversationTwo.
        local.syncActiveMembership(
            accountA,
            listOf(MyConversationDto(conversationOne.toString(), "group", "Group One", "2027-01-01T10:00:00Z", 1))
        )
        assertThat(database.conversationDao().getForAccount(accountA).first().map { it.id })
            .containsExactly(conversationOne)
        assertThat(database.conversationDao().getForAccount(accountB).first().map { it.id })
            .containsExactly(conversationTwo)
        assertThat(database.conversationParticipantDao().getParticipants(conversationTwo)
            .filter { it.user_id == accountA }.single().isActive).isFalse()
    }

    @Test
    fun membershipRefreshPreservesLocallyOwnedConversationMetadata(): Unit = runBlocking {
        val accountId = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        val local = ConversationLocalDataSource(database)
        local.syncActiveMembership(
            accountId,
            listOf(MyConversationDto(conversationId.toString(), "group", "Server title", "2027-01-01T10:00:00Z", 2))
        )

        val original = database.conversationDao().getByIdForAccount(conversationId, accountId)!!
        database.conversationDao().insert(
            original.copy(
                avatarUrl = "https://example.invalid/group.png",
                description = "Locally cached description",
                lastMessageId = UUID.randomUUID(),
                lastMessageAt = 1_735_000_000_000L,
                isMuted = true,
                isPinned = true,
                isArchived = true
            )
        )

        local.syncActiveMembership(
            accountId,
            listOf(MyConversationDto(conversationId.toString(), "group", "Updated server title", "2027-01-01T11:00:00Z", 1))
        )

        val refreshed = database.conversationDao().getByIdForAccount(conversationId, accountId)!!
        assertThat(refreshed.title).isEqualTo("Updated server title")
        assertThat(refreshed.updatedAt).isEqualTo(Instant.parse("2027-01-01T11:00:00Z").toEpochMilli())
        assertThat(refreshed.unreadCount).isEqualTo(1)
        assertThat(refreshed.createdAt).isEqualTo(original.createdAt)
        assertThat(refreshed.avatarUrl).isEqualTo("https://example.invalid/group.png")
        assertThat(refreshed.description).isEqualTo("Locally cached description")
        assertThat(refreshed.lastMessageId).isNotNull()
        assertThat(refreshed.lastMessageAt).isEqualTo(1_735_000_000_000L)
        assertThat(refreshed.isMuted).isTrue()
        assertThat(refreshed.isPinned).isTrue()
        assertThat(refreshed.isArchived).isTrue()
    }

    @Test
    fun malformedMembershipResponseDoesNotPartiallyChangeLocalMembership(): Unit = runBlocking {
        val accountId = UUID.randomUUID()
        val existingConversation = UUID.randomUUID()
        val local = ConversationLocalDataSource(database)
        local.syncActiveMembership(
            accountId,
            listOf(MyConversationDto(existingConversation.toString(), "group", "Existing", "2027-01-01T10:00:00Z", 0))
        )

        val failure = runCatching {
            local.syncActiveMembership(
                accountId,
                listOf(
                    MyConversationDto(UUID.randomUUID().toString(), "group", "Valid", "2027-01-01T11:00:00Z", 0),
                    MyConversationDto("not-a-uuid", "group", "Malformed", "2027-01-01T12:00:00Z", 0)
                )
            )
        }.exceptionOrNull()

        assertThat(failure).isNotNull()
        assertThat(database.conversationDao().getForAccount(accountId).first().map { it.id })
            .containsExactly(existingConversation)
    }

    @Test
    fun messageOutboxIsScopedToItsOwningAccount(): Unit = runBlocking {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        val messageId = UUID.randomUUID()
        database.userProfileDao().insert(
            UserProfile(user_id = accountA, display_name = "Account A")
        )
        database.conversationDao().insert(
            Conversation(id = conversationId, title = "Outbox isolation")
        )
        val message = Message(
            id = messageId,
            conversation_id = conversationId,
            sender_id = accountA,
            direction = "Sent",
            status = "Pending",
            body = "queued"
        )
        val outbox = MessageOutboxEntity(
            outboxId = UUID.randomUUID(),
            message_id = messageId,
            account_id = accountA,
            created_at = 10L,
            updated_at = 10L
        )
        database.messageOutboxDao().enqueue(message, outbox)

        assertThat(database.messageOutboxDao().pendingForAccount(accountA))
            .containsExactly(outbox)
        assertThat(database.messageOutboxDao().pendingForAccount(accountB)).isEmpty()
        assertThat(database.messageOutboxDao().deleteForAccount(outbox.outboxId, accountB))
            .isEqualTo(0)
        assertThat(database.messageOutboxDao().pendingForAccount(accountA))
            .containsExactly(outbox)
    }

    @Test
    fun outboxAttemptAndStaleRecoveryAreScopedToOwningAccount(): Unit = runBlocking {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        database.userProfileDao().insert(
            UserProfile(user_id = accountA, display_name = "Account A")
        )
        database.userProfileDao().insert(
            UserProfile(user_id = accountB, display_name = "Account B")
        )
        database.conversationDao().insert(
            Conversation(id = conversationId, title = "Outbox recovery")
        )
        val now = 10_000L
        val messageA = Message(
            id = UUID.randomUUID(), conversation_id = conversationId, sender_id = accountA,
            direction = "Sent", status = "Sending", body = "A"
        )
        val messageB = Message(
            id = UUID.randomUUID(), conversation_id = conversationId, sender_id = accountB,
            direction = "Sent", status = "Sending", body = "B"
        )
        val outboxA = MessageOutboxEntity(
            outboxId = UUID.randomUUID(), message_id = messageA.id, account_id = accountA,
            status = "Sending", attempt_count = 1, created_at = 1L, updated_at = 1L
        )
        val outboxB = MessageOutboxEntity(
            outboxId = UUID.randomUUID(), message_id = messageB.id, account_id = accountB,
            status = "Sending", attempt_count = 1, created_at = 1L, updated_at = 1L
        )
        database.messageOutboxDao().enqueue(messageA, outboxA)
        database.messageOutboxDao().enqueue(messageB, outboxB)

        assertThat(database.messageOutboxDao().recoverStaleSending(accountA, 5_000L, now))
            .isEqualTo(1)
        assertThat(database.messageOutboxDao().pendingForAccount(accountA).single().status)
            .isEqualTo("Retry")
        assertThat(database.messageOutboxDao().pendingForAccount(accountB)).isEmpty()
        assertThat(database.messageOutboxDao().updateForAccount(
            outboxA.outboxId, accountA, "Sending", now
        )).isEqualTo(1)
        assertThat(database.messageOutboxDao().pendingForAccount(accountA)).isEmpty()
        assertThat(database.messageOutboxDao().pendingForAccount(accountB)).isEmpty()
    }

    @Test
    fun outboxCannotClaimAnotherSendersMessage(): Unit = runBlocking {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        database.userProfileDao().insert(
            UserProfile(user_id = accountA, display_name = "Account A")
        )
        database.conversationDao().insert(
            Conversation(id = conversationId, title = "Outbox owner validation")
        )
        val message = Message(
            id = UUID.randomUUID(), conversation_id = conversationId, sender_id = accountA,
            direction = "Sent", status = "Pending", body = "owned by A"
        )
        val forgedOutbox = MessageOutboxEntity(
            outboxId = UUID.randomUUID(), message_id = message.id, account_id = accountB,
            created_at = 1L, updated_at = 1L
        )

        val failure = runCatching {
            database.messageOutboxDao().enqueue(message, forgedOutbox)
        }.exceptionOrNull()
        assertThat(failure).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(database.messageDao().getForConversation(conversationId, accountA).first()).isEmpty()
        assertThat(database.messageOutboxDao().pendingCount(accountB)).isEqualTo(0)
    }

    @Test
    fun callHistoryParticipantsAndEventsPersistLocally(): Unit = runBlocking {
        val now = Instant.parse("2026-12-30T14:00:00Z")
        val callId = UUID.randomUUID()
        val accountId = UUID.randomUUID()
        val callerId = accountId
        val peerId = UUID.randomUUID()
        val eventId = UUID.randomUUID()
        database.callDao().upsert(
            CallEntity(
                id = callId,
                accountId = accountId,
                conversationId = UUID.randomUUID(),
                callType = "video",
                callScope = "direct",
                initiatedBy = callerId,
                status = "connected",
                startedAt = now,
                answeredAt = now,
                createdAt = now,
                updatedAt = now
            )
        )
        database.callParticipantDao().upsertAll(
            listOf(
                CallParticipantEntity(
                    id = UUID.randomUUID(),
                    callId = callId,
                    userId = callerId,
                    participantStatus = "joined",
                    joinedAt = now,
                    audioEnabled = true,
                    videoEnabled = true,
                    connectionState = "connected",
                    createdAt = now
                ),
                CallParticipantEntity(
                    id = UUID.randomUUID(),
                    callId = callId,
                    userId = peerId,
                    participantStatus = "joined",
                    joinedAt = now,
                    audioEnabled = false,
                    videoEnabled = true,
                    connectionState = "connected",
                    createdAt = now
                )
            )
        )
        val event = CallEventEntity(
            id = eventId,
            callId = callId,
            actorId = callerId,
            eventType = "call_connected",
            metadataJson = "{}",
            createdAt = now
        )
        assertThat(database.callEventDao().insertIfAbsent(event)).isNotEqualTo(-1L)
        assertThat(database.callEventDao().insertIfAbsent(event)).isEqualTo(-1L)
        assertThat(database.callDao().observeHistory(accountId).first()).hasSize(1)
        assertThat(database.callDao().getById(accountId, callId)?.status).isEqualTo("connected")
        assertThat(database.callParticipantDao().getForCall(callId)).hasSize(2)
        assertThat(database.callEventDao().observeForCall(callId).first()).hasSize(1)
    }

    @Test
    fun profileCacheSurvivesDatabaseReopen(): Unit = runBlocking {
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
