package com.bedrockforge.studio.core

import android.content.Context
import com.bedrockforge.engine.pack.ManifestFormat

data class AppSettings(
    val accentTheme: String = "cyan",
    val reducedMotion: Boolean = false,
    val haptics: Boolean = true,
    val manifestFormat: ManifestFormat = ManifestFormat.STABLE_V2,
    val aiEndpoint: String = "",
    val aiModel: String = "",
    val aiApiKey: String = ""
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("bfs_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        accentTheme = prefs.getString("accent_theme", "cyan") ?: "cyan",
        reducedMotion = prefs.getBoolean("reduced_motion", false),
        haptics = prefs.getBoolean("haptics", true),
        manifestFormat = if (prefs.getString("manifest_format", "v2") == "v3") ManifestFormat.PREVIEW_V3 else ManifestFormat.STABLE_V2,
        aiEndpoint = prefs.getString("ai_endpoint", "") ?: "",
        aiModel = prefs.getString("ai_model", "") ?: "",
        aiApiKey = prefs.getString("ai_api_key", "") ?: ""
    )

    fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        val next = transform(load())
        prefs.edit()
            .putString("accent_theme", next.accentTheme)
            .putBoolean("reduced_motion", next.reducedMotion)
            .putBoolean("haptics", next.haptics)
            .putString("manifest_format", if (next.manifestFormat == ManifestFormat.PREVIEW_V3) "v3" else "v2")
            .putString("ai_endpoint", next.aiEndpoint)
            .putString("ai_model", next.aiModel)
            .putString("ai_api_key", next.aiApiKey)
            .apply()
        return next
    }
}
