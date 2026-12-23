package com.bedrockforge.studio.core

import com.bedrockforge.engine.reference.DetectedElement
import com.bedrockforge.engine.reference.ImageExtensionProvider
import com.bedrockforge.engine.reference.ImageGenerationProvider
import com.bedrockforge.engine.reference.VisionAnalysisProvider
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Optional OpenAI-compatible external provider. Never bundled with credentials:
 * endpoint, model and API key are supplied by the user at runtime in Settings.
 * No network call is made unless the user explicitly configures and invokes it.
 */
class OpenAiCompatibleProvider(
    private val endpoint: String,
    private val model: String,
    private val apiKey: String
) : VisionAnalysisProvider, ImageGenerationProvider, ImageExtensionProvider {
    override val name: String = "OpenAI-compatible ($model)"
    override val requiresInternet: Boolean = true

    init {
        require(endpoint.startsWith("http://") || endpoint.startsWith("https://")) { "Invalid endpoint URL" }
        require(model.isNotBlank()) { "Model name is required" }
    }

    override suspend fun analyze(pngBytes: ByteArray): Result<List<DetectedElement>> = runCatching {
        val b64 = Base64.getEncoder().encodeToString(pngBytes)
        val body = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", "text")
                            put("text", "Analyze this Minecraft Bedrock screenshot. Return ONLY a JSON array of objects with keys: label (string), category (one of SKY, BLOCK, ITEM, UI, SOUND, OTHER), confidence (0..1), notes (string). Identify visible sky style, blocks, items and HUD elements. Do not invent textures.")
                        })
                        put(JSONObject().apply {
                            put("type", "image_url")
                            put("image_url", JSONObject().apply {
                                put("url", "data:image/png;base64,$b64")
                            })
                        })
                    })
                })
            })
        }
        val response = postJson(endpoint, body.toString())
        val content = response.optJSONArray("choices")
            ?.optJSONObject(0)?.optJSONObject("message")?.optString("content", "")
            ?: throw IllegalStateException("Empty vision response")
        val cleaned = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val arr = JSONArray(cleaned)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val label = o.optString("label")
            if (label.isBlank()) return@mapNotNull null
            val cat = runCatching {
                com.bedrockforge.engine.model.AssetCategory.valueOf(o.optString("category", "OTHER").uppercase())
            }.getOrDefault(com.bedrockforge.engine.model.AssetCategory.OTHER)
            DetectedElement(
                label = label,
                category = cat,
                confidence = o.optDouble("confidence", 0.5).toFloat().coerceIn(0f, 1f),
                notes = o.optString("notes", "External vision result — verify before use")
            )
        }
    }

    override suspend fun generateTexture(
        prompt: String,
        referencePng: ByteArray?,
        width: Int,
        height: Int
    ): Result<ByteArray> = runCatching {
        val content = buildString {
            append("Minecraft Bedrock pixel-art texture, crisp nearest-neighbor pixels, no shading or perspective, ")
            append("exact $width by $height resolution, transparent background where appropriate. ")
            append(prompt)
        }
        val body = JSONObject().apply {
            put("model", model)
            put("prompt", content)
            put("size", "${nearestSupportedSize(width)}x${nearestSupportedSize(height)}")
            put("n", 1)
            put("response_format", "b64_json")
        }
        val response = postJson(endpoint, body.toString())
        val b64 = response.optJSONArray("data")?.optJSONObject(0)?.optString("b64_json", "")
            ?: throw IllegalStateException("Provider returned no image data")
        if (b64.isBlank()) throw IllegalStateException("Provider did not support image generation for this model")
        Base64.getDecoder().decode(b64)
    }

    override suspend fun extendSky(
        referencePng: ByteArray,
        targetWidth: Int,
        targetHeight: Int
    ): Result<ByteArray> = generateTexture(
        "Extend the sky reference into a seamless equirectangular 2:1 panorama preserving the palette and cloud style.",
        referencePng, targetWidth, targetHeight
    )

    private fun nearestSupportedSize(v: Int): Int = when {
        v <= 256 -> 256
        v <= 512 -> 512
        else -> 1024
    }

    private fun postJson(urlString: String, json: String): JSONObject {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.setRequestProperty("Content-Type", "application/json")
        if (apiKey.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $apiKey")
        conn.doOutput = true
        try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code < 400) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code >= 400) throw IllegalStateException("Provider HTTP $code: ${text.take(300)}")
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
