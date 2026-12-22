package com.ava2lon.tapchat.notifications

import android.media.MediaRecorder
import java.io.File
import java.io.IOException

/**
 * Wraps MediaRecorder to record audio to a temporary file. Callers request
 * RECORD_AUDIO permission before use. The recorded file can be read as an
 * InputStream and queued as an audio attachment via ConversationViewModel.
 */
class AudioRecorder(private val outputFile: File) {

    private val recorder = MediaRecorder()
    private var isRecording = false

    fun startRecording(): Boolean {
        if (isRecording) return false
        try {
            outputFile.parentFile.mkdirs()
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }
            isRecording = true
            return true
        } catch (e: IOException) {
            return false
        }
    }

    fun stopRecording(): Boolean {
        if (!isRecording) return false
        try {
            recorder.stop()
            recorder.reset()
            isRecording = false
            return true
        } catch (e: Exception) {
            return false
        }
    }

    fun cancelRecording() {
        try {
            recorder.stop()
        } catch (e: Exception) {
            // ignore
        }
        recorder.reset()
        isRecording = false
        outputFile.delete()
    }

    val recordedFile: File
        get() = outputFile

    val isRecordingState: Boolean
        get() = isRecording

    fun release() {
        if (isRecording) {
            try { recorder.stop() } catch (e: Exception) { /* ignore */ }
        }
        recorder.release()
    }
}
