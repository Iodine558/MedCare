package com.example.medcare.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

sealed interface MediaImportResult {
    data class Success(val media: ReviewMedia) : MediaImportResult
    data class Error(val message: String) : MediaImportResult
}

/**
 * Giữ ảnh và video đính kèm. Tham chiếu có ba dạng: `demo:` là ảnh mẫu trong ứng dụng,
 * `file:` là tệp trên máy (chế độ demo), `media:` là tệp trên máy chủ.
 */
class MediaVault(context: Context, private val client: () -> MedCareApiClient? = { null }) {
    private val appContext = context.applicationContext
    private val localFolder = File(appContext.filesDir, "media")
    private val cacheFolder = File(appContext.cacheDir, "media")

    /** Kiểm tra rồi chép tệp người dùng chọn; [onProgress] chạy từ 0 tới 1. */
    suspend fun import(uri: Uri, onProgress: (Float) -> Unit): MediaImportResult = withContext(Dispatchers.IO) {
        val mime = appContext.contentResolver.getType(uri)?.lowercase()
        val extension = mime?.let(ReviewRules::extension)
            ?: return@withContext MediaImportResult.Error(ReviewRules.mediaError(mime, 1, null) ?: "Tệp không được hỗ trợ.")
        val limit = if (ReviewRules.isVideo(mime)) ReviewRules.MAX_VIDEO_BYTES else ReviewRules.MAX_IMAGE_BYTES
        val knownSize = runCatching {
            appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()?.takeIf { it > 0 }
        if (knownSize != null && knownSize > limit) {
            return@withContext MediaImportResult.Error(requireNotNull(ReviewRules.mediaError(mime, knownSize, 0)))
        }
        localFolder.mkdirs()
        val name = "${UUID.randomUUID()}.$extension"
        val target = File(localFolder, name)
        var keep = false
        val remote = client()
        try {
            val copyShare = if (remote == null) 1f else 0.2f
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        copied += read
                        if (copied > limit) {
                            return@withContext MediaImportResult.Error(requireNotNull(ReviewRules.mediaError(mime, copied, 0)))
                        }
                        output.write(buffer, 0, read)
                        knownSize?.let { onProgress((copied.toFloat() / it).coerceAtMost(1f) * copyShare) }
                    }
                }
            } ?: return@withContext MediaImportResult.Error("Không mở được tệp đã chọn.")
            storedError(target, mime)?.let { return@withContext MediaImportResult.Error(it) }
            if (remote == null) {
                keep = true
                onProgress(1f)
                return@withContext MediaImportResult.Success(ReviewMedia("$LOCAL$name", mime))
            }
            val id = remote.uploadMedia(target, mime) { onProgress(copyShare + it * (1f - copyShare)) }
            MediaImportResult.Success(ReviewMedia("$REMOTE$id", mime))
        } catch (error: CancellationException) {
            throw error
        } catch (_: ApiException.OfflineException) {
            MediaImportResult.Error("Mạng chậm hoặc bị ngắt khi tải tệp lên. Kiểm tra kết nối rồi bấm Thử lại.")
        } catch (error: ApiException) {
            MediaImportResult.Error(error.message ?: "Máy chủ không nhận tệp này.")
        } catch (_: IOException) {
            MediaImportResult.Error("Không chép được tệp. Kiểm tra bộ nhớ máy rồi thử lại.")
        } catch (_: SecurityException) {
            MediaImportResult.Error("Ứng dụng không còn quyền đọc tệp này. Hãy chọn lại.")
        } finally {
            if (!keep) target.delete()
        }
    }

    /** Kiểm tra nội dung thật của tệp, không chỉ tin vào đuôi tệp. */
    private fun storedError(file: File, mime: String): String? {
        val duration = if (ReviewRules.isVideo(mime)) videoMillis(file) else null
        ReviewRules.mediaError(mime, file.length(), duration)?.let { return it }
        if (!ReviewRules.isVideo(mime)) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0) return "Tệp không phải ảnh hợp lệ."
        }
        return null
    }

    /** Tầng lưu trữ kiểm tra lại trước khi ghi đánh giá; tệp trên máy chủ do máy chủ kiểm tra. */
    fun errorFor(media: ReviewMedia): String? {
        if (media.ref.startsWith(REMOTE)) return null
        val file = localFile(media.ref)?.takeIf(File::exists) ?: return "Tệp đính kèm không còn trên máy. Hãy chọn lại."
        return storedError(file, media.mime)
    }

    private fun videoMillis(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun delete(ref: String) {
        localFile(ref)?.delete()
    }

    /** Tên tệp do ứng dụng sinh ra; chặn mọi tham chiếu trỏ ra ngoài thư mục media. */
    private fun localFile(ref: String): File? =
        ref.removePrefix(LOCAL).takeIf { it != ref && Regex("""[0-9a-f-]{36}\.\w{2,4}""").matches(it) }
            ?.let { File(localFolder, it) }

    /** Tệp để hiển thị; tệp trên máy chủ được tải một lần rồi giữ trong bộ nhớ đệm. */
    suspend fun open(ref: String): File? = withContext(Dispatchers.IO) {
        localFile(ref)?.let { return@withContext it.takeIf(File::exists) }
        val id = ref.removePrefix(REMOTE).takeIf { it != ref }?.toLongOrNull() ?: return@withContext null
        val cached = File(cacheFolder, id.toString())
        if (cached.exists()) return@withContext cached
        val remote = client() ?: return@withContext null
        cacheFolder.mkdirs()
        val partial = File(cacheFolder, "$id.part")
        try {
            remote.downloadMedia(id, partial)
            if (partial.renameTo(cached)) cached else null
        } catch (_: ApiException) {
            partial.delete()
            null
        }
    }

    /** Ảnh hoặc khung hình đầu của video, thu nhỏ để không tốn bộ nhớ. */
    suspend fun preview(media: ReviewMedia, maxSide: Int = 1600): Bitmap? = withContext(Dispatchers.IO) {
        val file = open(media.ref) ?: return@withContext null
        if (media.isVideo) {
            val retriever = MediaMetadataRetriever()
            return@withContext try {
                retriever.setDataSource(file.path)
                retriever.getFrameAtTime(0)
            } catch (_: RuntimeException) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    companion object {
        const val LOCAL = "file:"
        const val REMOTE = "media:"
        const val DEMO_XRAY = "demo:xray_chest"
    }
}
