package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.collect

/**
 * Realtime is the low-latency event path. History RPC reconciliation is still
 * required after the initial subscription and whenever the socket reconnects.
 */
class MessageRealtimeListener(private val client: SupabaseClient) {
    suspend fun observeConversation(
        conversationId: String,
        onSubscribed: suspend () -> Unit = {},
        onInsert: suspend (PostgresAction.Insert) -> Unit
    ) {
        require(conversationId.isNotBlank())
        val channel = client.channel("tapchat:conversation:$conversationId")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
            filter = "conversation_id=eq.$conversationId"
        }

        try {
            channel.subscribe(blockUntilSubscribed = true)
            onSubscribed()
            inserts.collect { action -> onInsert(action) }
        } finally {
            client.realtime.removeChannel(channel)
        }
    }
}