package com.bedrockforge.engine.reference

import com.bedrockforge.engine.imaging.ImageMath
import com.bedrockforge.engine.model.AssetCategory

data class VisualFingerprint(
    val averageRgb: Int,
    val dominantRgb: Int,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val palette: List<Int>,
    val pixelArtScore: Float,
    val edgeDensity: Float,
    val notes: List<String>
) {
    fun summary(): String = "Brightness ${(brightness * 100).roundInt()}% · Saturation ${(saturation * 100).roundInt()}% · Contrast ${(contrast * 100).roundInt()}%"

    private fun Float.roundInt(): Int = kotlin.math.round(this * 100).toInt() / 100
}

data class AssetMatch(
    val assetPath: String,
    val category: AssetCategory,
    val confidence: Float,
    val matchedBy: String,
    val verifiedExact: Boolean = false
)

data class DetectedElement(
    val label: String,
    val category: AssetCategory,
    val confidence: Float,
    val boundingBox: IntArray? = null,
    val notes: String = ""
)

data class ReconstructionItem(
    val id: String,
    val label: String,
    val category: AssetCategory,
    val targetPath: String,
    val source: Source,
    val approved: Boolean = false,
    val confidence: Float = 0f,
    val status: String = "pending"
) {
    enum class Source { ORIGINAL_MATCH, LOCAL_APPROXIMATION, GENERATED_BY_PROVIDER, MANUAL_UPLOAD }
}

data class ReconstructionPlan(
    val profileName: String,
    val createdAt: Long = System.currentTimeMillis(),
    val screenshotPaths: List<String>,
    val fingerprint: VisualFingerprint,
    val items: List<ReconstructionItem>,
    val skyApproximationIncluded: Boolean,
    val warnings: List<String>
)

data class ReferenceProfile(
    val id: String,
    val name: String,
    val screenshotPaths: List<String>,
    val fingerprint: VisualFingerprint,
    val detected: List<DetectedElement>,
    val matches: List<AssetMatch>,
    val generatedPaths: List<String> = emptyList(),
    val skyConfigJson: String? = null,
    val userCorrections: Map<String, String> = emptyMap(),
    val reconstructionSettings: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis()
)

data class WorldBlueprint(
    val id: String,
    val name: String,
    val referenceProfileId: String,
    val blockPalette: List<String>,
    val itemList: List<String>,
    val referenceImages: List<String>,
    val estimatedMaterials: Map<String, Int>,
    val buildSteps: List<String>,
    val createdAt: Long = System.currentTimeMillis()
)

interface VisionAnalysisProvider {
    val name: String
    val requiresInternet: Boolean
    suspend fun analyze(pngBytes: ByteArray): Result<List<DetectedElement>>
}

interface ImageGenerationProvider {
    val name: String
    val requiresInternet: Boolean
    suspend fun generateTexture(
        prompt: String,
        referencePng: ByteArray?,
        width: Int,
        height: Int
    ): Result<ByteArray>
}

interface ImageExtensionProvider {
    val name: String
    val requiresInternet: Boolean
    suspend fun extendSky(
        referencePng: ByteArray,
        targetWidth: Int,
        targetHeight: Int
    ): Result<ByteArray>
}

object LocalReferenceAnalyzer {
    /**
     * Extracts a real, reusable visual fingerprint using pixel statistics.
     * pixelArtScore rises when the image has few unique quantized colors and
     * strong flat regions; edgeDensity measures adjacent-pixel contrast.
     */
    fun fingerprint(pixels: IntArray, width: Int, height: Int): VisualFingerprint {
        val stats = ImageMath.analyzeColors(pixels, maxOf(1, (width * height) / 120_000), 16)
        val step = maxOf(1, minOf(width, height) / 96)
        var edges = 0
        var samples = 0
        var flatPairs = 0
        for (y in 0 until height - step step step) {
            for (x in 0 until width - step step step) {
                val a = pixels[y * width + x]
                val b = pixels[y * width + x + step]
                val c = pixels[(y + step) * width + x]
                val d1 = colorDelta(a, b)
                val d2 = colorDelta(a, c)
                if (d1 > 45 || d2 > 45) edges++
                if (d1 <= 8 && d2 <= 8) flatPairs++
                samples++
            }
        }
        val edgeDensity = if (samples == 0) 0f else edges.toFloat() / samples
        val flatRatio = if (samples == 0) 0f else flatPairs.toFloat() / samples
        val uniqueQuantized = stats.palette.size
        val pixelArt = ((flatRatio * 0.6f) + (1f - stats.saturation * 0.3f) + (1f / (1f + uniqueQuantized / 8f))).coerceIn(0f, 1f)
        val notes = mutableListOf<String>()
        if (pixelArt > 0.65f) notes += "Flat color regions and limited palette consistent with pixel-art textures."
        else notes += "Smooth gradients or photographic detail detected; may not reflect vanilla pixel-art source."
        if (stats.brightness > 0.7f) notes += "Bright, high-key palette."
        if (stats.saturation > 0.55f) notes += "Vivid / saturated color scheme."
        return VisualFingerprint(
            averageRgb = stats.averageRgb,
            dominantRgb = stats.dominant,
            brightness = stats.brightness,
            contrast = stats.contrast,
            saturation = stats.saturation,
            palette = stats.palette,
            pixelArtScore = pixelArt,
            edgeDensity = edgeDensity,
            notes = notes
        )
    }

    /**
     * Compares a reference crop against indexed candidate textures from an imported
     * pack using color statistics and pixel-level difference downscaled to 16x16.
     * Results are explicitly heuristic matches, never verified exact matches.
     */
    fun matchCandidates(
        crop: IntArray, cropW: Int, cropH: Int,
        candidates: List<Pair<String, IntArray>>
    ): List<AssetMatch> {
        val targetStats = ImageMath.analyzeColors(crop, maxOf(1, crop.size / 8000), 8)
        val targetSmall = ImageMath.resizeNearest(crop, cropW, cropH, 16, 16)
        return candidates.mapNotNull { (path, pixels) ->
            val w = kotlin.math.sqrt(pixels.size.toDouble()).toInt()
            if (w * w != pixels.size || w == 0) return@mapNotNull null
            val candStats = ImageMath.analyzeColors(pixels, maxOf(1, pixels.size / 8000), 8)
            val colorScore = ImageMath.colorSimilarity(targetStats, candStats)
            val small = ImageMath.resizeNearest(pixels, w, w, 16, 16)
            var diff = 0.0
            for (i in small.indices) {
                diff += colorDelta(small[i], targetSmall[i])
            }
            val pixelScore = (1.0 - (diff / (small.size * 441.0))).coerceIn(0.0, 1.0)
            val confidence = (colorScore * 0.55f + pixelScore.toFloat() * 0.45f).coerceIn(0f, 1f)
            val category = when {
                path.startsWith("textures/items/") -> AssetCategory.ITEM
                path.startsWith("textures/blocks/") -> AssetCategory.BLOCK
                path.startsWith("textures/ui/") -> AssetCategory.UI
                path.contains("cubemap") || path.contains("environment/") -> AssetCategory.SKY
                path.startsWith("sounds/") -> AssetCategory.SOUND
                else -> AssetCategory.OTHER
            }
            AssetMatch(path, category, confidence, "Local color + 16x16 pixel comparison", false)
        }.sortedByDescending { it.confidence }
    }

    private fun colorDelta(a: Int, b: Int): Double {
        val dr = ImageMath.red(a) - ImageMath.red(b)
        val dg = ImageMath.green(a) - ImageMath.green(b)
        val db = ImageMath.blue(a) - ImageMath.blue(b)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toDouble())
    }
}
