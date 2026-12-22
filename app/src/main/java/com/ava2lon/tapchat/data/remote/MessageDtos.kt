package com.ava2lon.tapchat.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class SendMessageParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_client_message_id") val clientMessageId: String,
    @SerialName("p_body") val body: String
)

@Serializable
data class ListMessagesParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_before") val before: String? = null,
    @SerialName("p_before_id") val beforeId: String? = null,
    @SerialName("p_limit") val limit: Int = 50
)

@Serializable
data class ListMessagesAfterParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_after") val after: String,
    @SerialName("p_after_id") val afterId: String,
    @SerialName("p_limit") val limit: Int = 100
)

@Serializable
data class MessageDto(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("client_message_id") val clientMessageId: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("edited_at") val editedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("message_type") val messageType: String = "text",
    @SerialName("reply_to_id") val replyToId: String? = null,
    @SerialName("metadata") val metadata: JsonObject = JsonObject(emptyMap())
)
