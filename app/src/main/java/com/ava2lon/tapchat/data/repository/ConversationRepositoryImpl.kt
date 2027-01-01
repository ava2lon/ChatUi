package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.data.remote.ConversationRemoteDataSource
import com.ava2lon.tapchat.database.Conversation
import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.model.GroupMember
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

class ConversationRepositoryImpl(
    private val local: ConversationLocalDataSource,
    private val remote: ConversationRemoteDataSource,
    private val authRepository: AuthRepository
) : ConversationRepository {

    override fun getConversations(): Flow<List<ConversationSummary>> =
        authRepository.observeSession().flatMapLatest { session ->
            val accountId = (session as? AuthSessionState.SignedIn)
                ?.userId
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            if (accountId == null) {
                flowOf(emptyList())
            } else {
                flow {
                    try {
                        val remoteRows = remote.listMyConversations()
                        local.syncActiveMembership(accountId, remoteRows)
                        emitAll(local.getConversations(accountId))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Do not expose a possibly stale membership cache when the
                        // authoritative active-membership refresh cannot be verified.
                        emit(emptyList())
                    }
                }
            }
        }

    override fun getConversation(conversationId: String): Flow<ConversationSummary?> =
        authRepository.observeSession().flatMapLatest { session ->
            val accountId = (session as? AuthSessionState.SignedIn)
                ?.userId
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            val id = runCatching { UUID.fromString(conversationId) }.getOrNull()
            if (accountId == null || id == null) {
                flowOf(null)
            } else {
                flow {
                    try {
                        val remoteRows = remote.listMyConversations()
                        local.syncActiveMembership(accountId, remoteRows)
                        val conversation = local.getConversation(id, accountId)
                        emit(conversation?.let {
                            ConversationSummary(
                                conversationId = it.id,
                                title = it.title ?: "Conversation",
                                avatarUrl = it.avatarUrl,
                                lastMessagePreview = null,
                                lastMessageAt = it.lastMessageAt ?: it.updatedAt,
                                unreadCount = it.unreadCount,
                                isGroup = it.isGroup,
                                description = it.description
                            )
                        })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emit(null)
                    }
                }
            }
        }

    override suspend fun startDirectConversation(otherUserId: String): String {
        val id = remote.startDirectConversation(UUID.fromString(otherUserId))
        local.insert(Conversation(id = id, isGroup = false, updatedAt = System.currentTimeMillis(), createdAt = System.currentTimeMillis()))
        return id.toString()
    }

    override suspend fun createGroupConversation(title: String, description: String?, memberIds: List<String>): String {
        val id = remote.createGroupConversation(title, description, memberIds.map(UUID::fromString))
        local.insert(Conversation(id = id, title = title, isGroup = true, updatedAt = System.currentTimeMillis(), createdAt = System.currentTimeMillis(), description = description))
        return id.toString()
    }

    override suspend fun getGroupMembers(conversationId: String): List<GroupMember> =
        remote.listGroupMembers(UUID.fromString(conversationId)).map {
            GroupMember(it.userId, it.username, it.displayName, it.role, it.joinedAt)
        }

    override suspend fun addGroupMember(conversationId: String, userId: String) =
        remote.addGroupMember(UUID.fromString(conversationId), UUID.fromString(userId))

    override suspend fun removeGroupMember(conversationId: String, userId: String) =
        remote.removeGroupMember(UUID.fromString(conversationId), UUID.fromString(userId))

    override suspend fun setGroupMemberAdmin(conversationId: String, userId: String, isAdmin: Boolean) =
        remote.setGroupMemberAdmin(UUID.fromString(conversationId), UUID.fromString(userId), isAdmin)

    override suspend fun updateGroupMetadata(conversationId: String, title: String, description: String?, avatarUrl: String?) {
        val id = UUID.fromString(conversationId)
        remote.updateGroupMetadata(id, title, description, avatarUrl)
        local.updateGroupMetadata(id, title, description, avatarUrl)
    }

    override suspend fun leaveGroup(conversationId: String) =
        remote.leaveGroup(UUID.fromString(conversationId))

    override suspend fun transferGroupOwnership(conversationId: String, newOwnerId: String) =
        remote.transferGroupOwnership(UUID.fromString(conversationId), UUID.fromString(newOwnerId))

    override suspend fun markAsRead(conversationId: String) =
        remote.markAsRead(UUID.fromString(conversationId))
}
