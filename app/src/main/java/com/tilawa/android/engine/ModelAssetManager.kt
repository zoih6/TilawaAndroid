package com.tilawa.android.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val stage: String, // "model", "reference", "warmup"
    val stageLabelAr: String,
    val loadedBytes: Long,
    val totalBytes: Long,
    val fromCache: Boolean
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (loadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ReadyAssets(
    val tier: ModelTierSpec,
    val modelFile: File,
    val referenceFile: File
)

class ModelAssetManager(
    private val context: Context,
    private val assetBase: String = DEFAULT_ASSET_BASE
) {
    private val storageDir: File = File(context.filesDir, "tilawa_v2_cache").apply { mkdirs() }

    fun getModelFile(tier: ModelTierSpec): File = File(storageDir, tier.storageKey())

    fun getReferenceFile(): File = File(storageDir, "ref-v3.json")

    fun isModelCached(tier: ModelTierSpec): Boolean {
        val file = getModelFile(tier)
        return file.exists() && file.length() == tier.bytes
    }

    fun isReferenceCached(): Boolean {
        val file = getReferenceFile()
        return file.exists() && file.length() > 1_000_000L
    }

    fun totalCachedSizeBytes(): Long =
        storageDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        storageDir.listFiles()?.forEach { it.delete() }
    }

    suspend fun ensureAssets(
        tier: ModelTierSpec,
        onProgress: (DownloadProgress) -> Unit
    ): ReadyAssets = withContext(Dispatchers.IO) {
        val modelFile = getModelFile(tier)
        if (isModelCached(tier)) {
            onProgress(DownloadProgress("model", "تحميل النموذج من الذاكرة المحلية", tier.bytes, tier.bytes, true))
        } else {
            downloadAndVerify(
                url = tier.downloadUrl(assetBase),
                target = modelFile,
                expectedBytes = tier.bytes,
                expectedSha256 = tier.sha256,
                stage = "model",
                stageLabelAr = "تنزيل النموذج الصوتي (${tier.sizeMb()}) لمرة واحدة...",
                onProgress = onProgress
            )
        }

        val refFile = getReferenceFile()
        if (isReferenceCached()) {
            onProgress(DownloadProgress("reference", "تحميل المرجع الصوتي من الجهاز", refFile.length(), refFile.length(), true))
        } else {
            val refUrl = "${assetBase.trimEnd('/')}/$REFERENCE_V3_PATH"
            downloadAndVerify(
                url = refUrl,
                target = refFile,
                expectedBytes = REFERENCE_V3_EXPECTED_BYTES,
                expectedSha256 = null,
                stage = "reference",
                stageLabelAr = "تنزيل فهرس القراءات الصوتي (8.5 MB)...",
                onProgress = onProgress
            )
        }

        ReadyAssets(tier = tier, modelFile = modelFile, referenceFile = refFile)
    }

    private suspend fun downloadAndVerify(
        url: String,
        target: File,
        expectedBytes: Long,
        expectedSha256: String?,
        stage: String,
        stageLabelAr: String,
        onProgress: (DownloadProgress) -> Unit
    ) {
        val tempFile = File(storageDir, "${target.name}.tmp")
        if (tempFile.exists()) tempFile.delete()

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            requestMethod = "GET"
            setRequestProperty("Accept", "*/*")
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("فشل التنزيل برمز HTTP $code من $url")
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            val digest = if (expectedSha256 != null) MessageDigest.getInstance("SHA-256") else null

            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastEmit = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest?.update(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastEmit >= 128 * 1024 || downloaded == total) {
                            lastEmit = downloaded
                            onProgress(DownloadProgress(stage, stageLabelAr, downloaded, total, false))
                        }
                    }
                    output.flush()
                }
            }

            if (expectedSha256 != null && digest != null) {
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(expectedSha256, ignoreCase = true)) {
                    tempFile.delete()
                    throw SecurityException("فشل التحقق من سلامة النموذج (SHA-256 mismatch)")
                }
            }

            if (target.exists()) target.delete()
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }
}
