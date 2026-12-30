package com.ava2lon.tapchat.media.data.recording

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.ava2lon.tapchat.media.domain.repository.VoiceRecordingRepository
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.domain.repository.VoiceRecordingState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class VoiceRecordingRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val remote: MediaRemoteDataSource
) : VoiceRecordingRepository, DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val operationMutex = Mutex()
    private val mutableState = MutableStateFlow(VoiceRecordingState())
    private var recorder: MediaRecorder? = null
    private var recordingJob: Job? = null
    private var startedAt = 0L
    private var activeOutputPath: String? = null
    private var recordingOwnerAccountId: java.util.UUID? = null

    override val state: StateFlow<VoiceRecordingState> = mutableState.asStateFlow()

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override suspend fun start(outputPath: String) = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            val accountId = remote.currentUserId() ?: error("Sign in before recording a voice message.")
            check(recorder == null) { "A voice recording is already active." }
            val output = prepareOutputFile(outputPath)
            val active = createRecorder()
            try {
                active.setAudioSource(MediaRecorder.AudioSource.MIC)
                active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                active.setAudioEncodingBitRate(64_000)
                active.setAudioSamplingRate(44_100)
                active.setOutputFile(output.absolutePath)
                active.prepare()
                active.start()
                recorder = active
                recordingOwnerAccountId = accountId
                activeOutputPath = output.absolutePath
                startedAt = SystemClock.elapsedRealtime()
                mutableState.value = VoiceRecordingState(isRecording = true, outputPath = output.absolutePath)
                startMetering()
            } catch (error: Throwable) {
                runCatching { active.reset() }
                runCatching { active.release() }
                output.delete()
                recorder = null
                activeOutputPath = null
                recordingOwnerAccountId = null
                startedAt = 0L
                mutableState.value = VoiceRecordingState(error = error.message ?: "Unable to start voice recording.")
                throw error
            }
        }
    }

    override suspend fun finish(): String = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            val active = recorder ?: error("No voice recording is active.")
            val currentOwner = remote.currentUserId()
            if (recordingOwnerAccountId != currentOwner) {
                cancelLocked()
                error("Voice recording cancelled because the signed-in account changed.")
            }
            val path = activeOutputPath ?: error("Voice recording output is unavailable.")
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
            recordingJob?.cancel()
            recordingJob = null
            try {
                active.stop()
            } catch (error: RuntimeException) {
                File(path).delete()
                mutableState.value = VoiceRecordingState(error = "Recording was too short or could not be finalized.")
                throw IllegalStateException("Recording was too short or could not be finalized.", error)
            } finally {
                runCatching { active.reset() }
                runCatching { active.release() }
                recorder = null
                activeOutputPath = null
                recordingOwnerAccountId = null
                startedAt = 0L
            }
            val output = File(path)
            check(elapsed >= MIN_RECORDING_MS && output.isFile && output.length() >= MIN_RECORDING_BYTES) {
                output.delete()
                mutableState.value = VoiceRecordingState(error = "Record a little longer before sending.")
                "Voice recording is too short."
            }
            mutableState.value = VoiceRecordingState(
                isRecording = false,
                elapsedMs = elapsed,
                outputPath = path,
                waveform = mutableState.value.waveform
            )
            path
        }
    }

    override suspend fun cancel() = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            cancelLocked()
        }
    }

    private fun cancelLocked() {
        recordingJob?.cancel()
        recordingJob = null
        val active = recorder
        recorder = null
        runCatching { active?.stop() }
        runCatching { active?.reset() }
        runCatching { active?.release() }
        activeOutputPath?.let { File(it).delete() }
        activeOutputPath = null
        recordingOwnerAccountId = null
        startedAt = 0L
        mutableState.value = VoiceRecordingState()
    }

    override fun onStop(owner: LifecycleOwner) {
        scope.launch { cancel() }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        // Serialize final cleanup with any in-flight start/finish operation before closing the scope.
        scope.launch {
            cancel()
            scope.cancel()
        }
    }

    /**
     * Recording output is restricted to the app-private staging directory. Never delete
     * a caller-supplied path until its canonical parent and generated filename are checked.
     */
    private fun prepareOutputFile(outputPath: String): File {
        val stagingDirectory = File(context.filesDir, "media/staging")
        if (!stagingDirectory.exists() && !stagingDirectory.mkdirs()) {
            error("Voice recording storage is unavailable.")
        }
        require(stagingDirectory.isDirectory) { "Voice recording storage is unavailable." }

        val canonicalDirectory = stagingDirectory.canonicalFile
        val output = File(outputPath).canonicalFile
        require(output.parentFile == canonicalDirectory) {
            "Voice recording output must be inside private staging storage."
        }
        require(output.name.matches(Regex("voice-[0-9a-fA-F-]{36}\\.m4a"))) {
            "Invalid voice recording output filename."
        }
        if (output.exists()) {
            require(output.isFile) { "Voice recording output is not a regular file." }
            check(output.delete()) { "Previous voice recording could not be cleared." }
        }
        return output
    }

    @Suppress("DEPRECATION")
    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()

    private fun startMetering() {
        recordingJob?.cancel()
        recordingJob = scope.launch {
            while (isActive) {
                val sample = operationMutex.withLock {
                    val active = recorder ?: return@withLock null
                    val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                    val amplitude = runCatching { active.maxAmplitude }.getOrDefault(0)
                    elapsed to amplitude
                } ?: break
                val normalized = (kotlin.math.ln1p(sample.second.toDouble()) / kotlin.math.ln1p(32767.0))
                    .toFloat().coerceIn(0.04f, 1f)
                mutableState.update { current ->
                    current.copy(
                        elapsedMs = sample.first,
                        waveform = (current.waveform + normalized).takeLast(MAX_WAVEFORM_SAMPLES)
                    )
                }
                delay(METER_INTERVAL_MS)
            }
        }
    }

    private companion object {
        const val MIN_RECORDING_MS = 800L
        const val MIN_RECORDING_BYTES = 512L
        const val METER_INTERVAL_MS = 100L
        const val MAX_WAVEFORM_SAMPLES = 80
    }
}
