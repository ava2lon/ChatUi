package com.ava2lon.tapchat.calling.data.remote

import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.putJsonObject

/**
 * Typed client for the trusted Metered Global SFU proxy.
 *
 * The Metered app secret is never present in this class or sent to the device.
 * All provider requests are performed by the authenticated Supabase Edge Function.
 */
@Singleton
class SupabaseMeteredGroupSfuRepository @Inject constructor(
    private val provider: SupabaseClientProvider,
    private val deviceIdProvider: CallDeviceIdProvider
) {
    suspend fun createSession(callId: UUID, offer: SfuSessionDescription): SfuCreatedSession {
        require(offer.type == "offer" && offer.sdp.isNotBlank())
        return invoke(
            buildJsonObject {
                put("action", "create_session")
                put("call_id", callId.toString())
                put("device_id", deviceIdProvider.getOrCreate().toString())
                putJsonObject("session_description") {
                    put("type", offer.type)
                    put("sdp", offer.sdp)
                }
            }
        ).body()
    }

    suspend fun publishTracks(
        callId: UUID,
        sessionId: String,
        tracks: List<SfuPublishedTrack>,
        offer: SfuSessionDescription
    ): SfuActionResponse {
        require(sessionId.isNotBlank())
        require(tracks.isNotEmpty() && tracks.size <= 4)
        require(offer.type == "offer" && offer.sdp.isNotBlank())
        return invoke(
            buildJsonObject {
                put("action", "publish_track")
                put("call_id", callId.toString())
                put("device_id", deviceIdProvider.getOrCreate().toString())
                put("session_id", sessionId)
                put("session_description", offer.toJson())
                putJsonArray("tracks") {
                    tracks.forEach { track ->
                        add(buildJsonObject {
                            put("trackId", track.trackId)
                            put("mid", track.mid)
                            track.customTrackName?.let { put("customTrackName", it) }
                        })
                    }
                }
            }
        ).body()
    }

    suspend fun listTracks(callId: UUID): SfuTrackList {
        return invoke(
            buildJsonObject {
                put("action", "list_tracks")
                put("call_id", callId.toString())
                put("device_id", deviceIdProvider.getOrCreate().toString())
            }
        ).body()
    }

    suspend fun subscribeTracks(
        callId: UUID,
        sessionId: String,
        tracks: List<SfuRemoteTrackReference>
    ): SfuActionResponse {
        require(sessionId.isNotBlank())
        require(tracks.isNotEmpty() && tracks.size <= 32)
        return invoke(
            buildJsonObject {
                put("action", "subscribe_track")
                put("call_id", callId.toString())
                put("device_id", deviceIdProvider.getOrCreate().toString())
                put("session_id", sessionId)
                putJsonArray("tracks") {
                    tracks.forEach { track ->
                        add(buildJsonObject {
                            put("remoteSessionId", track.remoteSessionId)
                            put("remoteTrackId", track.remoteTrackId)
                        })
                    }
                }
            }
        ).body()
    }

    suspend fun renegotiate(
        callId: UUID,
        sessionId: String,
        description: SfuSessionDescription
    ): SfuActionResponse {
        require(sessionId.isNotBlank() && description.sdp.isNotBlank())
        return invoke(
            buildJsonObject {
                put("action", "renegotiate")
                put("call_id", callId.toString())
                put("device_id", deviceIdProvider.getOrCreate().toString())
                put("session_id", sessionId)
                put("session_description", description.toJson())
            }
        ).body()
    }

    private suspend fun invoke(body: JsonObject) =
        (provider.client ?: throw BackendUnavailableException()).functions.invoke(
            function = "tapchat-group-sfu",
            body = body
        )

    private fun SfuSessionDescription.toJson() = buildJsonObject {
        put("type", type)
        put("sdp", sdp)
    }
}

@Serializable
data class SfuSessionDescription(
    val type: String,
    val sdp: String
)

@Serializable
data class SfuCreatedSession(
    @SerialName("session_id") val sessionId: String,
    @SerialName("session_description") val sessionDescription: SfuSessionDescription
)

@Serializable
data class SfuPublishedTrack(
    val trackId: String,
    val mid: String,
    val customTrackName: String? = null
)

@Serializable
data class SfuRemoteTrackReference(
    val remoteSessionId: String,
    val remoteTrackId: String
)

@Serializable
data class SfuRemoteTrack(
    @SerialName("session_id") val sessionId: String,
    @SerialName("track_id") val trackId: String,
    @SerialName("track_kind") val trackKind: String,
    val mid: String? = null,
    @SerialName("owner_user_id") val ownerUserId: String,
    @SerialName("owner_device_id") val ownerDeviceId: String
)

@Serializable
data class SfuTrackList(
    val tracks: List<SfuRemoteTrack>
)

@Serializable
data class SfuActionResponse(
    val result: JsonObject? = null
)
