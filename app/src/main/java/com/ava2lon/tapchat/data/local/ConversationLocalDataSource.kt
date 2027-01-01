package com.ava2lon.tapchat.data.local

import androidx.room.withTransaction
import com.ava2lon.tapchat.data.remote.MyConversationDto
import com.ava2lon.tapchat.database.Conversation
import com.ava2lon.tapchat.database.ConversationParticipant
import com.ava2lon.tapchat.database.TapChatDatabase
import com.ava2lon.tapchat.database.UserProfile
import com.ava2lon.tapchat.domain.model.ConversationSummary
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ConversationLocalDataSource(
    private val database: TapChatDatabase
) {
    private val conversationDao get() = database.conversationDao()

    fun getConversations(accountId: UUID): Flow<List<ConversationSummary>> =
        conversationDao.getForAccount(accountId).map { conversations ->
            conversations.map { conversation ->
                ConversationSummary(
                    conversationId = conversation.id,
                    title = conversation.title ?: "Conversation",
                    avatarUrl = conversation.avatarUrl,
                    lastMessagePreview = null,
                    lastMessageAt = conversation.lastMessageAt ?: conversation.updatedAt,
                    unreadCount = conversation.unreadCount,
                    isGroup = conversation.isGroup,
                    description = conversation.description
                )
            }
        }

    suspend fun getConversation(id: UUID, accountId: UUID): Conversation? =
        conversationDao.getByIdForAccount(id, accountId)

    suspend fun syncActiveMembership(accountId: UUID, remoteRows: List<MyConversationDto>) {
        val now = System.currentTimeMillis()
        val parsed = remoteRows.map { row ->
            val conversationId = UUID.fromString(row.id)
            val updatedAt = Instant.parse(row.updatedAt).toEpochMilli()
            val lastReadAt = row.lastReadAt?.let { Instant.parse(it).toEpochMilli() }
            val kind = row.kind.lowercase()
            require(kind == "direct" || kind == "group") { "Unsupported conversation kind." }
            Conversation(
                id = conversationId,
                title = row.title,
                isGroup = kind == "group",
                updatedAt = updatedAt,
                createdAt = updatedAt,
                unreadCount = row.unreadCount
            ) to lastReadAt
        }
        require(parsed.map { it.first.id }.distinct().size == parsed.size) {
            "Membership response contains duplicate conversation IDs."
        }

        // A complete, successfully decoded RPC response is reconciled atomically.
        // Any fetch/decode/validation failure occurs before this transaction and leaves
        // the previous cache untouched; the caller must not display it as fresh.
        database.withTransaction {
            database.userProfileDao().insert(
                database.userProfileDao().getById(accountId)
                    ?: UserProfile(user_id = accountId, created_at = now, updated_at = now)
            )
            // Insert only missing rows, then update fields owned by the server.
            // REPLACE would reset local creation time, avatar/description, pin/mute,
            // archive state and last-message metadata on every membership refresh.
            conversationDao.insertMissing(parsed.map { it.first })
            parsed.forEach { (conversation, lastReadAt) ->
                conversationDao.updateRemoteSummary(
                    id = conversation.id,
                    title = conversation.title,
                    isGroup = conversation.isGroup,
                    updatedAt = conversation.updatedAt,
                    unreadCount = conversation.unreadCount
                )
            }
            val participantDao = database.conversationParticipantDao()
            participantDao.reconcileAccountMembership(
                accountId = accountId,
                activeConversationIds = parsed.map { it.first.id },
                now = now
            )
            parsed.forEach { (conversation, lastReadAt) ->
                participantDao.updateLastReadAt(accountId, conversation.id, lastReadAt)
            }
        }
    }

    suspend fun insert(conversation: Conversation) = conversationDao.insert(conversation)

    suspend fun updateGroupMetadata(
        id: UUID,
        title: String,
        description: String?,
        avatarUrl: String?
    ) = conversationDao.updateGroupMetadata(
        id, title, description, avatarUrl, System.currentTimeMillis()
    )
}
