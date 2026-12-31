package com.ava2lon.tapchat.calling.data.remote

import com.ava2lon.tapchat.calling.domain.model.IceServer
import com.ava2lon.tapchat.calling.domain.repository.CallIceServerRepository
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Singleton
class SupabaseCallIceServerRepository @Inject constructor(
    private val provider: SupabaseClientProvider
) : CallIceServerRepository {
    override suspend fun getIceServers(callId: UUID): List<IceServer> {
        val response = client().functions.invoke(
            function = "tapchat-call-ice-servers",
            body = buildJsonObject { put("call_id", callId.toString()) }
        ).body<IceServerResponse>()
        return response.iceServers.map {
            IceServer(it.urls, it.username, it.credential)
        }.also { require(it.isNotEmpty()) { "No ICE servers were returned by the trusted backend." } }
    }

    private fun client() = provider.client ?: throw BackendUnavailableException()

    @Serializable
    private data class IceServerResponse(
        @SerialName("ice_servers") val iceServers: List<IceServerDto>,
        @SerialName("expires_in_seconds") val expiresInSeconds: Int
    )

    @Serializable
    private data class IceServerDto(
        val urls: List<String>,
        val username: String? = null,
        val credential: String? = null
    )
}
