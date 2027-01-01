package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import com.google.mlkit.common.MlKit
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withContext

/** The AI that some phones bring along. Android keeps it and runs it for the apps. */
interface LocalModel {
    enum class Status {
        Missing,
        CanDownload,
        Downloading,
        Ready,

        /** It is there, but does not even say how it is. */
        Silent,
    }

    class Trouble(val kind: Kind, cause: Throwable? = null) : Exception(kind.name, cause) {
        enum class Kind {
            /** Android only answers the app that is in front. */
            NotInFront,
            Busy,

            /** The app has used it so much that it would drain the battery. */
            BatteryLimit,
            TooLong,

            /** The end of the answer is missing. */
            CutOff,
            DiskFull,
            Other,
        }
    }

    suspend fun status(): Status

    /** Tells which share of it has arrived, as far as that is known. Ends with the download. */
    fun download(): Flow<Float?>

    /** @param picture what the question is about, or null */
    suspend fun answer(prompt: String, picture: Bitmap? = null): String

    /** What the phone calls it, such as nano-v4. Null if it does not say. */
    suspend fun name(): String?

    companion object {
        /** Null on a phone that is too old for Google's library. */
        fun ofThisPhone(context: Context): LocalModel? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) GeminiNano(context.applicationContext) else null
    }
}

/** Gemini Nano, through Google's library. */
@RequiresApi(Build.VERSION_CODES.O)
private class GeminiNano(context: Context) : LocalModel {
    private val library by lazy { client(context) }

    /** The first time takes a while: the library looks through the whole app file for its parts. */
    private suspend fun model() = withContext(Dispatchers.IO) { library }

    override suspend fun status(): LocalModel.Status = try {
        when (model().checkStatus()) {
            FeatureStatus.AVAILABLE -> LocalModel.Status.Ready
            FeatureStatus.DOWNLOADING -> LocalModel.Status.Downloading
            FeatureStatus.DOWNLOADABLE -> LocalModel.Status.CanDownload
            else -> LocalModel.Status.Missing
        }
    } catch (e: GenAiException) {
        when (e.errorCode) {
            ErrorCode.NOT_AVAILABLE,
            ErrorCode.NOT_SUPPORTED,
            ErrorCode.FEATURE_NOT_FOUND,
            ErrorCode.AICORE_INCOMPATIBLE,
            ErrorCode.NEEDS_SYSTEM_UPDATE,
            -> LocalModel.Status.Missing
            else -> LocalModel.Status.Silent
        }
    }

    override fun download(): Flow<Float?> {
        var size = 0L
        return flow { emitAll(model().download()) }.transform { news ->
            when (news) {
                is DownloadStatus.DownloadStarted -> {
                    size = news.bytesToDownload
                    emit(null)
                }
                is DownloadStatus.DownloadProgress -> emit(if (size > 0) (news.totalBytesDownloaded.toFloat() / size).coerceAtMost(1f) else null)
                is DownloadStatus.DownloadFailed -> throw trouble(news.e)
                else -> Unit
            }
        }.catch { throw if (it is GenAiException) trouble(it) else it }
    }

    override suspend fun name(): String? = try {
        model().getBaseModelName().ifEmpty { null }
    } catch (_: GenAiException) {
        null
    }

    override suspend fun answer(prompt: String, picture: Bitmap?): String {
        val order = if (picture == null) GenerateContentRequest.Builder(TextPart(prompt)) else GenerateContentRequest.Builder(ImagePart(picture), TextPart(prompt))
        val answer = try {
            model().generateContent(order.build()).candidates.firstOrNull()
        } catch (e: GenAiException) {
            throw trouble(e)
        }
        if (answer?.finishReason == Candidate.FinishReason.MAX_TOKENS) throw LocalModel.Trouble(LocalModel.Trouble.Kind.CutOff)
        return answer?.text.orEmpty()
    }

    private fun trouble(e: GenAiException) = LocalModel.Trouble(
        when (e.errorCode) {
            ErrorCode.BACKGROUND_USE_BLOCKED -> LocalModel.Trouble.Kind.NotInFront
            ErrorCode.BUSY -> LocalModel.Trouble.Kind.Busy
            ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> LocalModel.Trouble.Kind.BatteryLimit
            ErrorCode.REQUEST_TOO_LARGE -> LocalModel.Trouble.Kind.TooLong
            ErrorCode.NOT_ENOUGH_DISK_SPACE -> LocalModel.Trouble.Kind.DiskFull
            else -> LocalModel.Trouble.Kind.Other
        },
        e,
    )

    private companion object {
        private var isStarted = false

        /** The library must be started once, and only once. The app and the keyboard both need it. */
        @Synchronized
        fun client(context: Context): GenerativeModel {
            if (!isStarted) MlKit.initialize(context)
            isStarted = true
            return Generation.getClient()
        }
    }
}
