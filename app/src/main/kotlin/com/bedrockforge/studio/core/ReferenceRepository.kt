package com.bedrockforge.studio.core

import com.bedrockforge.engine.reference.ReferenceProfile
import com.bedrockforge.engine.reference.WorldBlueprint
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.UUID

class ReferenceRepository(private val baseDir: File) {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val root = File(baseDir, "references").apply { mkdirs() }
    private val shotsDir = File(root, "screenshots").apply { mkdirs() }
    private val profilesFile = File(root, "profiles.json")
    private val blueprintsFile = File(root, "blueprints.json")

    fun saveScreenshot(bytes: ByteArray, name: String = "shot"): String {
        val id = UUID.randomUUID().toString()
        val file = File(shotsDir, "${id}_${name.replace(Regex("[^A-Za-z0-9_.-]"), "_")}.png")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun screenshotFile(path: String): File? = File(path).takeIf { it.isFile }

    fun profiles(): List<ReferenceProfile> {
        if (!profilesFile.isFile) return emptyList()
        return runCatching<List<ReferenceProfile>> {
            gson.fromJson(profilesFile.readText(), object : TypeToken<List<ReferenceProfile>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun saveProfile(profile: ReferenceProfile) {
        val list = profiles().filterNot { it.id == profile.id } + profile
        profilesFile.writeText(gson.toJson(list))
    }

    fun deleteProfile(id: String) {
        profilesFile.writeText(gson.toJson(profiles().filterNot { it.id == id }))
    }

    fun blueprints(): List<WorldBlueprint> {
        if (!blueprintsFile.isFile) return emptyList()
        return runCatching<List<WorldBlueprint>> {
            gson.fromJson(blueprintsFile.readText(), object : TypeToken<List<WorldBlueprint>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun saveBlueprint(blueprint: WorldBlueprint) {
        blueprintsFile.writeText(gson.toJson(blueprints().filterNot { it.id == blueprint.id } + blueprint))
    }

    fun deleteBlueprint(id: String) {
        blueprintsFile.writeText(gson.toJson(blueprints().filterNot { it.id == id }))
    }
}
