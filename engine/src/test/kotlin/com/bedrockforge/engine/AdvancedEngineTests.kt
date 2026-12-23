package com.bedrockforge.engine

import com.bedrockforge.engine.imaging.ImageMath
import com.bedrockforge.engine.json.JsonHelpers
import com.bedrockforge.engine.json.StrictJson
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.model.ProjectInfo
import com.bedrockforge.engine.model.Severity
import com.bedrockforge.engine.pack.ArchiveUtil
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.engine.pack.ManifestFormat
import com.bedrockforge.engine.pack.ManifestGenerator
import com.bedrockforge.engine.pack.PackBuilder
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.validation.PackValidator
import com.bedrockforge.engine.version.VersionCompatibility
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AdvancedEngineTests {
    private fun tempDir(prefix: String): File = Files.createTempDirectory(prefix).toFile()

    private fun solidPng(w: Int, h: Int, color: Int): ByteArray =
        PngCodec.encode(IntArray(w * h) { color }, w, h)

    private fun basePack(root: File, version: MinecraftVersion = MinecraftVersion(1, 21, 0)): ProjectInfo {
        val project = ProjectInfo(
            name = "Advanced Test",
            description = "Test description",
            targetVersion = version,
            behaviorHeaderUuid = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
            behaviorModuleUuid = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
        )
        val dir = File(root, "project").apply { mkdirs() }
        File(dir, "assets/textures/items").mkdirs()
        File(dir, "pack_icon.png").writeBytes(solidPng(64, 64, ImageMath.argb(255, 30, 210, 230)))
        return project
    }

    @Test
    fun addonExportProducesTwoIndependentManifestsWithDependency() {
        val root = tempDir("bfs-addon")
        val project = basePack(root).copy(packType = PackType.ADDON)
        val built = PackBuilder.build(File(root, "project"), project, File(root, "out"))
        val rpManifest = File(built.outputDirectory, "${PackBuilder.safeFolderName(project.displayName)}_RP/manifest.json")
        val bpManifest = File(built.outputDirectory, "${PackBuilder.safeFolderName(project.displayName)}_BP/manifest.json")
        assertTrue(rpManifest.isFile)
        assertTrue(bpManifest.isFile)
        val rp = JsonParser.parseString(rpManifest.readText()).asJsonObject
        val bp = JsonParser.parseString(bpManifest.readText()).asJsonObject
        assertEquals("resources", rp.getAsJsonArray("modules").get(0).asJsonObject.get("type").asString)
        assertEquals("data", bp.getAsJsonArray("modules").get(0).asJsonObject.get("type").asString)
        assertEquals(project.headerUuid,
            bp.getAsJsonArray("dependencies").get(0).asJsonObject.get("uuid").asString)
        val report = PackValidator.validate(built.outputDirectory)
        assertTrue("Add-on should validate: ${report.issues}", report.isValid)
    }

    @Test
    fun definitionRegistryHandlesAtlasBlocksAndSounds() {
        val item = DefinitionStore.registerItemTexture(
            DefinitionStore.initialContent("textures/item_texture.json", "Pack"),
            "custom_sword", "textures/items/custom_sword")
        assertEquals(listOf("textures/items/custom_sword"),
            DefinitionStore.listAtlasReferences(item))
        val terrain = DefinitionStore.registerTerrainTexture(
            DefinitionStore.initialContent("textures/terrain_texture.json", "Pack"),
            "ruby", "textures/blocks/ruby")
        assertEquals(listOf("textures/blocks/ruby"), DefinitionStore.listAtlasReferences(terrain))
        val blocks = DefinitionStore.registerBlockMapping(
            DefinitionStore.initialContent("blocks.json", "Pack"), "demo:ruby", "ruby", "stone")
        assertTrue(blocks.contains("demo:ruby"))
        assertTrue(blocks.contains("\"sound\": \"stone\""))
        val sound = DefinitionStore.registerSound(
            DefinitionStore.initialContent("sounds/sound_definitions.json", "Pack"),
            "custom.step", "sounds/custom_step")
        assertTrue(sound.contains("custom.step"))
        assertTrue(sound.contains("sounds/custom_step"))
        assertNull(StrictJson.check(sound))
    }

    @Test
    fun validatorAutoRepairsSafeIssuesOnly() {
        val root = tempDir("bfs-repair").apply { mkdirs() }
        File(root, "manifest.json").writeText("""{"format_version": 2, "header": {"uuid": "11111111-1111-1111-1111-111111111111", "version": [1,0,0], "min_engine_version": [1,21,0]}, "modules": []}""")
        File(root, "textures").mkdirs()
        File(root, "textures/item_texture.json").writeText("""{"texture_name": "atlas.items"}""")
        val before = PackValidator.validate(root)
        assertTrue(before.issues.any { it.code == "MISSING_NAME" && it.autoRepairable })
        assertTrue(before.issues.any { it.code == "MISSING_MODULES" })
        assertTrue(before.issues.any { it.code == "MISSING_TEXTURE_DATA" })
        before.issues.filter { it.autoRepairable }.forEach { assertTrue(PackValidator.autoRepair(root, it)) }
        val after = PackValidator.validate(root)
        assertFalse(after.issues.any { it.code == "MISSING_NAME" })
        assertFalse(after.issues.any { it.code == "MISSING_MODULES" })
        assertFalse(after.issues.any { it.code == "MISSING_TEXTURE_DATA" })
    }

    @Test
    fun conflictRenameNeverOverwritesExistingAsset() {
        val root = tempDir("bfs-rename")
        val projectDir = File(root, "project").apply { mkdirs() }
        File(projectDir, "assets/textures/items").mkdirs()
        File(projectDir, "assets/textures/items/gem.png").writeBytes(solidPng(4, 4, ImageMath.argb(255, 10, 20, 30)))
        val out = File(root, "out").apply { mkdirs() }
        File(out, "textures/items/gem.png").parentFile?.mkdirs()
        val original = solidPng(4, 4, ImageMath.argb(255, 200, 10, 10))
        File(out, "textures/items/gem.png").writeBytes(original)
        val result = PackBuilder.build(projectDir, ProjectInfo(name = "Rename"), out, policy = ConflictPolicy.RENAME)
        assertArrayEquals(original, File(out, "textures/items/gem.png").readBytes())
        assertTrue(File(out, "textures/items/gem_1.png").isFile)
        assertTrue(result.conflicts.any { it.relativePath == "textures/items/gem.png" && it.resolution.contains("renamed") })
    }

    @Test
    fun versionCompatibilityDetectsUnsupportedSky() {
        val old = VersionCompatibility.check("overworld_cubemap", MinecraftVersion(1, 15, 0))
        assertFalse(old.supported)
        assertTrue(old.issues.first().contains("1.16.0"))
        val modern = VersionCompatibility.check("overworld_cubemap", MinecraftVersion(1, 21, 0))
        assertTrue(modern.supported)
        assertTrue(VersionCompatibility.check("manifest_v3", MinecraftVersion(1, 21, 0)).experimental)
    }

    @Test
    fun manifestGeneratorProducesValidBehaviorAndDependencies() {
        val project = ProjectInfo(name = "Dep", dependencies = listOf(
            com.bedrockforge.engine.model.PackDependency("cccccccc-cccc-cccc-cccc-cccccccccccc", listOf(1, 0, 0))))
        val manifest = ManifestGenerator.generateBehaviorManifest(project)
        assertNull(StrictJson.check(manifest))
        val root = JsonParser.parseString(manifest).asJsonObject
        assertEquals("data", root.getAsJsonArray("modules").get(0).asJsonObject.get("type").asString)
        assertTrue(ManifestGenerator.isValidUuid(project.headerUuid))
        assertFalse(ManifestGenerator.isValidUuid("not-a-uuid"))
    }

    @Test
    fun imageTransformsAndSkyApproximationAreDeterministic() {
        val pixels = IntArray(8 * 8) { i -> ImageMath.argb(255, (i * 7) % 256, (i * 13) % 256, (i * 29) % 256) }
        val (rot, rw, rh) = ImageMath.rotate90(pixels, 8, 8, true)
        assertEquals(8, rw); assertEquals(8, rh)
        assertEquals(pixels[0], rot[7])
        val flipped = ImageMath.flip(pixels, 8, 8, true)
        assertEquals(pixels[0], flipped[7])
        val resized = ImageMath.resizeNearest(pixels, 8, 8, 16, 16)
        assertEquals(256, resized.size)
        assertEquals(pixels[0], resized[0])
        val faces = ImageMath.screenshotToApproxCubemap(pixels, 8, 8, 16)
        assertEquals(6, faces.size)
        faces.forEach { assertEquals(256, it.size) }
        val stats = ImageMath.analyzeColors(pixels, 1, 8)
        assertTrue(stats.brightness in 0f..1f)
        assertTrue(stats.contrast >= 0f)
    }

    @Test
    fun archiveRejectsCorruptZipAndExtractsValidZip() {
        val root = tempDir("bfs-zip")
        val bad = File(root, "corrupt.mcpack").apply { writeBytes("this is not a zip".toByteArray()) }
        assertThrows(Exception::class.java) { ArchiveUtil.list(bad) }
        val good = File(root, "good.mcpack")
        ArchiveUtil.writeZipFromEntries(good, mapOf(
            "manifest.json" to """{"format_version":2}""".toByteArray(),
            "textures/items/a.png" to solidPng(4, 4, -0x1000000)
        ))
        val entries = ArchiveUtil.list(good)
        assertEquals(2, entries.size)
        assertEquals("""{"format_version":2}""", ArchiveUtil.readText(good, "manifest.json"))
        val dest = File(root, "out")
        val written = ArchiveUtil.extractAll(good, dest)
        assertEquals(2, written.size)
        assertArrayEquals(solidPng(4, 4, -0x1000000), File(dest, "textures/items/a.png").readBytes())
    }

    @Test
    fun strictJsonReportsLineAndColumn() {
        val err = StrictJson.check("{\n  \"a\": 1,\n  \"b\": [1, 2,]\n}")
        assertNotNull(err)
        assertTrue(err!!.line >= 3)
        assertEquals("Trailing comma in array", err.message)
        val obj = StrictJson.parseOrNull("""{"version": [1, 21, 0], "semver": "1.21.0"}""")!!.asJsonObject
        assertEquals(listOf(1, 21, 0), JsonHelpers.versionArray(obj.get("version")))
        assertEquals(listOf(1, 21, 0), JsonHelpers.versionString(obj.get("semver")))
    }

    @Test
    fun validatorDoubleChecksManifestUuidMatchingModule() {
        val root = tempDir("bfs-dup").apply { mkdirs() }
        File(root, "manifest.json").writeText("""{"format_version": 2, "header": {"name": "P", "uuid": "11111111-1111-1111-1111-111111111111", "version": [1,0,0], "min_engine_version": [1,21,0]}, "modules": [{"type": "resources", "uuid": "11111111-1111-1111-1111-111111111111", "version": [1,0,0]}]}""")
        val report = PackValidator.validate(root)
        assertTrue(report.issues.any { it.code == "DUPLICATE_UUID" && it.severity == Severity.ERROR })
        assertEquals(1, report.errors.count { it.code == "DUPLICATE_UUID" })
    }
}
