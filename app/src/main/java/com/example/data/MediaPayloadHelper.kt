package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val MEDIA_TAG = "MediaPayloadHelper"
const val MAX_ATTACHMENT_BASE64_CHARS = 350_000
const val MAX_VOICE_NOTE_SECONDS = 60L

data class RecordedVoiceNote(
    val base64Data: String,
    val durationSec: Long
)

object MediaPayloadHelper {

    suspend fun compressPhotoToBase64(
        context: Context,
        uri: Uri,
        maxSidePx: Int = 720,
        maxBase64Chars: Int = 280_000
    ): String? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxSidePx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext null

            val rotated = applyExifRotation(context, uri, decoded)
            if (rotated !== decoded) decoded.recycle()

            var working = scaleToMaxSide(rotated, maxSidePx)
            if (working !== rotated) rotated.recycle()

            val qualities = listOf(76, 62, 48, 36)
            var resultBase64: String? = null
            for (pass in 0..1) {
                for (q in qualities) {
                    val out = ByteArrayOutputStream()
                    working.compress(Bitmap.CompressFormat.JPEG, q, out)
                    val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    if (encoded.length <= maxBase64Chars) {
                        resultBase64 = encoded
                        break
                    }
                }
                if (resultBase64 != null) break
                val smaller = scaleToMaxSide(working, (maxSidePx * 0.65f).toInt().coerceAtLeast(320))
                if (smaller !== working) {
                    working.recycle()
                    working = smaller
                }
            }
            working.recycle()
            resultBase64
        } catch (e: Exception) {
            Log.w(MEDIA_TAG, "Failed to compress photo for transfer", e)
            null
        }
    }

    fun decodeBase64Bytes(base64: String?): ByteArray? {
        if (base64.isNullOrBlank()) return null
        return runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull()
    }

    private fun scaleToMaxSide(source: Bitmap, maxSidePx: Int): Bitmap {
        val largest = maxOf(source.width, source.height)
        if (largest <= maxSidePx || largest <= 0) return source
        val ratio = maxSidePx.toFloat() / largest.toFloat()
        val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun applyExifRotation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) bitmap
            else {
                val matrix = Matrix().apply { postRotate(degrees) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }
        } catch (_: Exception) {
            bitmap
        }
    }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Result<Unit> {
        stopAndDiscard()
        return try {
            val file = File(context.cacheDir, "voice_${UUID.randomUUID()}.m4a")
            outputFile = file
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(24_000)
                setMaxDuration((MAX_VOICE_NOTE_SECONDS * 1000L).toInt())
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = rec
            startedAtMs = System.currentTimeMillis()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(MEDIA_TAG, "Failed to start voice recorder", e)
            stopAndDiscard()
            Result.failure(e)
        }
    }

    suspend fun stopAndEncode(): Result<RecordedVoiceNote> = withContext(Dispatchers.IO) {
        val file = outputFile
        val rec = recorder
        val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L)
            .coerceIn(1L, MAX_VOICE_NOTE_SECONDS)
        recorder = null
        outputFile = null
        try {
            rec?.stop()
        } catch (e: Exception) {
            Log.w(MEDIA_TAG, "Recorder stop threw (recording may be too short)", e)
        } finally {
            runCatching { rec?.release() }
        }
        try {
            if (file == null || !file.exists() || file.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("Recording was empty. Hold a little longer."))
            }
            val bytes = file.readBytes()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (encoded.length > MAX_ATTACHMENT_BASE64_CHARS) {
                return@withContext Result.failure(IllegalStateException("Voice note is too large. Keep clips under 60 seconds."))
            }
            Result.success(RecordedVoiceNote(base64Data = encoded, durationSec = elapsedSec))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { file?.delete() }
        }
    }

    fun stopAndDiscard() {
        val rec = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        runCatching { file?.delete() }
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private var tempFile: File? = null
    var activeMessageId: String? = null
        private set

    fun toggle(
        messageId: String,
        base64Audio: String,
        onStarted: () -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (activeMessageId == messageId && mediaPlayer != null) {
            stop()
            onCompleted()
            return
        }
        stop()
        val bytes = MediaPayloadHelper.decodeBase64Bytes(base64Audio)
        if (bytes == null || bytes.isEmpty()) {
            onError("Audio clip could not be decoded.")
            return
        }
        try {
            val file = File(context.cacheDir, "play_${messageId.take(24)}.m4a")
            file.writeBytes(bytes)
            tempFile = file
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stop()
                    onCompleted()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    onError("Could not play this voice note.")
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = player
            activeMessageId = messageId
            onStarted()
        } catch (e: Exception) {
            Log.e(MEDIA_TAG, "Failed to play voice note", e)
            stop()
            onError("Could not play this voice note.")
        }
    }

    fun stop() {
        activeMessageId = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { tempFile?.delete() }
        tempFile = null
    }
}
