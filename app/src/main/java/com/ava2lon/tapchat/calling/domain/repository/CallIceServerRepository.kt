package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.IceServer
import java.util.UUID

interface CallIceServerRepository {
    suspend fun getIceServers(callId: UUID): List<IceServer>
}
