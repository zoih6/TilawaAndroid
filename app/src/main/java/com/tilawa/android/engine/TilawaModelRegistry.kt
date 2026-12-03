package com.tilawa.android.engine

import android.app.ActivityManager
import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class StateTensorSpec(
    val name: String,
    val shape: List<Int>,
    val dtype: String
)

@Serializable
data class FbankSpec(
    val mels: Int = 80,
    val frameShiftMs: Int = 10,
    val frameLengthMs: Int = 25,
    val highFreq: Int = -400,
    val snipEdges: Boolean = true,
    val padValue: Float = -23.0259f
)

@Serializable
data class ModelManifest(
    val schema: Int = 2,
    val id: String,
    val profile: String,
    val format: String,
    val arch: String,
    val vocab: String,
    val inventory: String,
    val vocabSize: Int,
    val tokens: String,
    val blank: Int = 0,
    val wordBoundary: Int = 1,
    val sampleRate: Int = 16000,
    val frameMs: Int = 40,
    val auxFrameMs: Int = 20,
    val fbank: FbankSpec = FbankSpec(),
    val window: Int = 45,
    val shift: Int = 32,
    val chunkSize: Int = 16,
    val leftContext: Int = 128,
    val file: String = "model.onnx",
    val states: List<StateTensorSpec> = emptyList()
)

@Serializable
data class ModelTierSpec(
    val tier: String, // "lite" or "full"
    val id: String,
    val version: String,
    val base: String,
    val bytes: Long,
    val sha256: String,
    val supported: List<String>,
    val manifest: ModelManifest
) {
    fun storageKey(): String = "${id}@${version}_${manifest.file}"
    fun downloadUrl(assetBase: String = DEFAULT_ASSET_BASE): String =
        "${assetBase.trimEnd('/')}/${base.trimStart('/')}${manifest.file}"

    fun sizeMb(): String = String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

@Serializable
data class ModelRegistryFile(
    val schema: Int = 1,
    val tiers: List<ModelTierSpec>
)

enum class PreferredTier(val key: String, val arabicLabel: String) {
    AUTO("auto", "تلقائي حسب الجهاز"),
    LITE("lite", "خفيف (24.7 MB — موصى به للهواتف)"),
    FULL("full", "كامل (67.8 MB — أعلى دقة)")
}

const val DEFAULT_ASSET_BASE = "https://tilawa.dev/v2/"
const val REFERENCE_V3_PATH = "reference/ref-v3.json"
const val REFERENCE_V3_EXPECTED_BYTES = 8_517_218L

object TilawaModelRegistry {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cached: ModelRegistryFile? = null

    fun load(context: Context): ModelRegistryFile {
        cached?.let { return it }
        val raw = context.assets.open("models-v2.json").bufferedReader().use { it.readText() }
        return json.decodeFromString<ModelRegistryFile>(raw).also { cached = it }
    }

    /**
     * Mirrors Tilawa v2's `tier: "auto"` rule:
     * Devices with < 4 GB RAM default to `lite` (24.7 MB); >= 4 GB can run `full` or `lite`.
     * On mobile Android, `lite` runs smoothly on all ARMv7/ARM64 devices (93.3% precision / 80.0% recall).
     */
    fun resolveTier(context: Context, preferred: PreferredTier): ModelTierSpec {
        val registry = load(context)
        val tierName = when (preferred) {
            PreferredTier.LITE -> "lite"
            PreferredTier.FULL -> "full"
            PreferredTier.AUTO -> {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val memInfo = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(memInfo)
                val totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
                if (totalGb < 6.0) "lite" else "full"
            }
        }
        return registry.tiers.firstOrNull { it.tier == tierName }
            ?: registry.tiers.first()
    }
}
