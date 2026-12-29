package com.ava2lon.tapchat.data.remote
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.json.JsonObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
@Singleton
class SupabaseConversationRealtimeDataSource @Inject constructor(private val provider:SupabaseClientProvider) {
 fun observe(conversationId:UUID):Flow<Unit> = flow {
  val client=provider.client?:throw BackendUnavailableException()
  val channel=client.realtime.channel("conversation:$conversationId"){isPrivate=true}
  try {
   channel.subscribe(blockUntilSubscribed=true)
   emit(Unit)
   emitAll(merge(
    channel.broadcastFlow<JsonObject>("INSERT"),
    channel.broadcastFlow<JsonObject>("UPDATE"),
    channel.broadcastFlow<JsonObject>("DELETE")
   ).map{Unit})
  } finally {
   runCatching { client.realtime.removeChannel(channel) }
  }
 }
}
