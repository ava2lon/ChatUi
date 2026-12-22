package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Realtime is the low-latency event path. History RPC reconciliation is still
 * required after the initial subscription and whenever the socket reconnects.
 *
 * The stream is intentionally not filtered in the SDK DSL because the
 * PostgresChangeFilter.filter property is not public in the pinned SDK.
 * Supabase RLS limits visible rows; the repository validates the conversation
 * ID before persisting each message event.
 */
class MessageRealtimeListener(private val client: SupabaseClient) {
    suspend fun observeConversation(
        conversationId: String,
        onSubscribed: suspend () -> Unit = {},
        onReadCursorChanged: suspend () -> Unit = {},
        onInsert: suspend (PostgresAction.Insert) -> Unit
    ) {
        require(conversationId.isNotBlank())
        val channel = client.channel("tapchat:conversation:$conversationId")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }
        val readCursorUpdates = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "conversation_members"
        }

        try {
            channel.subscribe(blockUntilSubscribed = true)
            onSubscribed()
            coroutineScope {
                launch {
                    readCursorUpdates.collect {
                        onReadCursorChanged()
                    }
                }
                inserts.collect { action -> onInsert(action) }
            }
        } finally {
            client.realtime.removeChannel(channel)
        }
    }
}
