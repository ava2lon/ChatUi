package com.ava2lon.tapchat.media.data.processing

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.ava2lon.tapchat.media.domain.MediaValidationPolicy
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.model.ProcessedMedia
import com.ava2lon.tapchat.media.domain.repository.MediaProcessingRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class AndroidMediaProcessingRepository @Inject constructor(
    @ApplicationContext private val context: Context
) : MediaProcessingRepository {
    private val resolver: ContentResolver = context.contentResolver

    suspend fun readSelection(uri: Uri): MediaSelection = withContext(Dispatchers.IO) {
        var name: String? = null
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) name = cursor.getString(nameIndex)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        if (size <= 0L) {
            size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L }
                .getOrDefault(-1L)
        }
        MediaSelection(
            sourceUri = uri.toString(),
            displayName = safeDisplayName(name ?: uri.lastPathSegment ?: "attachment"),
            declaredMimeType = resolver.getType(uri),
            sizeBytes = size
        )
    }

    override suspend fun inspect(selection: MediaSelection): ProcessedMedia = withContext(Dispatchers.IO) {
        val staged = copyUriToPrivateFile(selection.sourceUri, "original")
        try {
            val actualSize = staged.length()
            val mime = detectMime(staged, selection.declaredMimeType)
            val verifiedSelection = selection.copy(sizeBytes = actualSize)
            val validation = if (selection.requestedType == com.ava2lon.tapchat.media.domain.model.AttachmentType.VOICE) MediaValidationPolicy.validateVoice(verifiedSelection, mime) else MediaValidationPolicy.validateSource(verifiedSelection, mime)
            require(validation.accepted) { validation.reason ?: "Unsupported media." }
            val dimensions = if (validation.attachmentType?.name == "IMAGE") imageDimensions(staged) else null
            val duration = if (validation.attachmentType?.name in setOf("VIDEO", "AUDIO", "VOICE")) {
                durationMillis(staged)
            } else null
            ProcessedMedia(
                localPath = staged.absolutePath,
                mimeType = validation.normalizedMimeType ?: mime,
                sizeBytes = actualSize,
                width = dimensions?.first,
                height = dimensions?.second,
                durationMs = duration,
                checksumSha256 = sha256File(staged)
            )
        } catch (error: Throwable) {
            staged.delete()
            throw error
        }
    }

    override suspend fun processImage(
        selection: MediaSelection,
        outputPath: String,
        maxDimensionPx: Int,
        quality: Int
    ): ProcessedMedia = withContext(Dispatchers.IO) {
        require(maxDimensionPx in 320..4096)
        require(quality in 50..100)
        val uri = Uri.parse(selection.sourceUri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Unable to open selected image.")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid image file." }
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Unable to decode selected image.")
        val orientation = resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            ?: ExifInterface.ORIENTATION_NORMAL
        val corrected = applyExifOrientation(decoded, orientation)
        val output = File(outputPath).apply { parentFile?.mkdirs() }
        try {
            FileOutputStream(output).use { stream ->
                val format = if (selection.declaredMimeType == "image/png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                check(corrected.compress(format, quality, stream)) { "Image encoding failed." }
                stream.fd.sync()
            }
            require(output.length() in 1..MediaValidationPolicy.MAX_IMAGE_BYTES) {
                "Compressed image still exceeds the upload size limit."
            }
            val mime = if (selection.declaredMimeType == "image/png") "image/png" else "image/jpeg"
            ProcessedMedia(
                localPath = output.absolutePath,
                mimeType = mime,
                sizeBytes = output.length(),
                width = corrected.width,
                height = corrected.height,
                checksumSha256 = sha256File(output)
            )
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (corrected !== decoded) corrected.recycle()
            decoded.recycle()
        }
    }

    override suspend fun createVideoThumbnail(sourcePath: String, outputPath: String): String? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(sourcePath)
            val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@withContext null
            val output = File(outputPath).apply { parentFile?.mkdirs() }
            FileOutputStream(output).use { stream ->
                check(frame.compress(Bitmap.CompressFormat.JPEG, 82, stream))
                stream.fd.sync()
            }
            frame.recycle()
            output.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    override suspend fun sha256(sourcePath: String): String = withContext(Dispatchers.IO) {
        sha256File(File(sourcePath))
    }

    private fun copyUriToPrivateFile(source: String, prefix: String): File {
        val directory = File(context.filesDir, "media/staging").apply { mkdirs() }
        val target = File(directory, "$prefix-${UUID.randomUUID()}.bin")
        var copied = 0L
        try {
            resolver.openInputStream(Uri.parse(source))?.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        copied += read
                        require(copied <= MediaValidationPolicy.MAX_DOCUMENT_BYTES) { "File exceeds the 50 MiB upload limit." }
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            } ?: error("Unable to open selected content URI.")
            require(copied > 0L) { "Empty files are not supported." }
            return target
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private fun detectMime(file: File, declared: String?): String {
        val header = ByteArray(16)
        val count = file.inputStream().use { it.read(header) }
        fun starts(vararg bytes: Int) = count >= bytes.size && bytes.indices.all { (header[it].toInt() and 0xff) == bytes[it] }
        val normalized = declared?.substringBefore(';')?.trim()?.lowercase()
        return when {
            starts(0xff, 0xd8, 0xff) -> "image/jpeg"
            starts(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
            count >= 6 && String(header, 0, 3, Charsets.US_ASCII) == "GIF" -> "image/gif"
            count >= 12 && String(header, 0, 4, Charsets.US_ASCII) == "RIFF" && String(header, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
            count >= 12 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp" && String(header, 8, 4, Charsets.US_ASCII) in setOf("M4A ", "M4B ", "M4P ") -> "audio/mp4"
            count >= 12 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp" && String(header, 8, 4, Charsets.US_ASCII) == "qt  " -> "video/quicktime"
            count >= 8 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp" -> detectMp4Mime(file) ?: "application/octet-stream"
            count >= 4 && starts(0x1a, 0x45, 0xdf, 0xa3) && normalized in setOf("video/webm", "audio/webm") -> normalized!!
            count >= 12 && String(header, 0, 4, Charsets.US_ASCII) == "RIFF" && String(header, 8, 4, Charsets.US_ASCII) == "WAVE" -> "audio/wav"
            starts(0x4f, 0x67, 0x67, 0x53) -> "audio/ogg"
            count >= 3 && String(header, 0, 3, Charsets.US_ASCII) == "ID3" -> "audio/mpeg"
            count >= 2 && (header[0].toInt() and 0xff) == 0xff && (header[1].toInt() and 0xf6) == 0xf0 -> "audio/aac"
            starts(0x25, 0x50, 0x44, 0x46, 0x2d) -> "application/pdf"
            starts(0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1) && normalized in setOf("application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint") -> normalized!!
            starts(0x50, 0x4b, 0x03, 0x04) && normalized in setOf(
                "application/zip",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            ) -> normalized!!
            normalized == "text/plain" && isUtf8Text(file) -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun detectMp4Mime(file: File): String? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var hasVideo = false
            var hasAudio = false
            for (index in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) hasVideo = true
                if (mime.startsWith("audio/")) hasAudio = true
            }
            when { hasVideo -> "video/mp4"; hasAudio -> "audio/mp4"; else -> null }
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun isUtf8Text(file: File): Boolean = runCatching {
        val buffer = ByteArray(8192)
        val count = file.inputStream().use { it.read(buffer) }
        if (count <= 0) return@runCatching false
        val sample = buffer.copyOf(count)
        if (sample.any { it == 0.toByte() }) return@runCatching false
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(sample))
        true
    }.getOrDefault(false)

    private fun imageDimensions(file: File): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
    }

    private fun durationMillis(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        while (maxOf(width / sample, height / sample) > maxDimension * 2) sample *= 2
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.preScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.preScale(-1f, 1f) }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun safeDisplayName(value: String): String =
        value.substringAfterLast('/').substringAfterLast('\\').take(255).ifBlank { "attachment" }
}
