package com.ava2lon.tapchat.calling.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRoute
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRouteRepository
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRouteType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

@Singleton
class AndroidCallAudioRouteRepository @Inject constructor(
    @ApplicationContext context: Context
) : CallAudioRouteRepository {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var previousMode: Int? = null
    private var scoStarted = false

    override suspend fun startCallAudio() {
        if (previousMode == null) previousMode = manager.mode
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener { /* Call coordinator observes interruption state. */ }
                .setWillPauseWhenDucked(false)
                .build()
            focusRequest = request
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    override suspend fun stopCallAudio() {
        if (scoStarted) {
            @Suppress("DEPRECATION")
            manager.stopBluetoothSco()
            scoStarted = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let(manager::abandonAudioFocusRequest)
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(null)
        }
        previousMode?.let { manager.mode = it }
        previousMode = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.clearCommunicationDevice()
        @Suppress("DEPRECATION")
        run { manager.isSpeakerphoneOn = false }
    }

    override fun observeRoutes(): Flow<List<CallAudioRoute>> = callbackFlow {
        fun publish() { trySend(readRoutes()) }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = publish()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = publish()
        }
        manager.registerAudioDeviceCallback(callback, null)
        publish()
        awaitClose { manager.unregisterAudioDeviceCallback(callback) }
    }

    override suspend fun selectRoute(routeId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val id = routeId.toIntOrNull() ?: error("Invalid audio route.")
            val device = manager.availableCommunicationDevices.firstOrNull { it.id == id }
                ?: error("Audio route is no longer available.")
            check(manager.setCommunicationDevice(device)) { "Android rejected the requested audio route." }
            return
        }

        when (routeId) {
            ROUTE_SPEAKER -> {
                @Suppress("DEPRECATION")
                run { manager.isSpeakerphoneOn = true }
                if (scoStarted) {
                    @Suppress("DEPRECATION")
                    manager.stopBluetoothSco()
                    scoStarted = false
                }
            }
            ROUTE_EARPIECE -> {
                @Suppress("DEPRECATION")
                run { manager.isSpeakerphoneOn = false }
                if (scoStarted) {
                    @Suppress("DEPRECATION")
                    manager.stopBluetoothSco()
                    scoStarted = false
                }
            }
            ROUTE_BLUETOOTH -> {
                @Suppress("DEPRECATION")
                manager.startBluetoothSco()
                @Suppress("DEPRECATION")
                manager.isBluetoothScoOn = true
                scoStarted = true
            }
            ROUTE_WIRED -> {
                @Suppress("DEPRECATION")
                run { manager.isSpeakerphoneOn = false }
            }
            else -> error("Unsupported audio route.")
        }
    }

    private fun readRoutes(): List<CallAudioRoute> {
        val devices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.availableCommunicationDevices
        } else {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }
        val selectedId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.communicationDevice?.id?.toString()
        } else null
        val result = mutableListOf<CallAudioRoute>()
        devices.forEach { device ->
            val route = when (device.type) {
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> CallAudioRouteType.EARPIECE
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> CallAudioRouteType.SPEAKER
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER -> CallAudioRouteType.BLUETOOTH
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET -> CallAudioRouteType.WIRED_HEADSET
                else -> CallAudioRouteType.UNKNOWN
            }
            if (route != CallAudioRouteType.UNKNOWN) {
                val selected = if (selectedId != null) selectedId == device.id.toString() else when (route) {
                    CallAudioRouteType.SPEAKER -> manager.isSpeakerphoneOn
                    CallAudioRouteType.BLUETOOTH -> manager.isBluetoothScoOn
                    CallAudioRouteType.EARPIECE -> !manager.isSpeakerphoneOn && !manager.isBluetoothScoOn
                    else -> false
                }
                val routeId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) device.id.toString() else when (route) {
                    CallAudioRouteType.SPEAKER -> ROUTE_SPEAKER
                    CallAudioRouteType.EARPIECE -> ROUTE_EARPIECE
                    CallAudioRouteType.BLUETOOTH -> ROUTE_BLUETOOTH
                    CallAudioRouteType.WIRED_HEADSET -> ROUTE_WIRED
                    else -> device.id.toString()
                }
                result += CallAudioRoute(routeId, route, device.productName.toString(), selected)
            }
        }
        return result.distinctBy { it.type }.ifEmpty {
            listOf(CallAudioRoute(ROUTE_EARPIECE, CallAudioRouteType.EARPIECE, "Phone", true))
        }
    }

    companion object {
        private const val ROUTE_SPEAKER = "speaker"
        private const val ROUTE_EARPIECE = "earpiece"
        private const val ROUTE_BLUETOOTH = "bluetooth"
        private const val ROUTE_WIRED = "wired"
    }
}
