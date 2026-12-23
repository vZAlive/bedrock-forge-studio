package com.bedrockforge.engine

import com.bedrockforge.engine.imaging.ImageMath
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
import com.bedrockforge.engine.pack.PackImporter
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.reference.LocalReferenceAnalyzer
import com.bedrockforge.engine.validation.PackValidator
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

class EngineTests {
    private fun tempDir(prefix: String): File = Files.createTempDirectory(prefix).toFile()

    private fun solidPng(w: Int, h: Int, color: Int): ByteArray {
        val pixels = IntArray(w * h) { color }
        return PngCodec.encode(pixels, w, h)
    }

    @Test
    fun manifestIsValidFormat2AndHasDistinctUuids() {
        val project = ProjectInfo(name = "Test Pack", packType = PackType.RESOURCE,
            targetVersion = MinecraftVersion(1, 21, 0))
        val json = ManifestGenerator.generate(project)
        assertNull(StrictJson.check(json))
        val root = JsonParser.parseString(json).asJsonObject
        assertEquals(2, root.get("format_version").asInt)
        val header = root.getAsJsonObject("header")
        assertEquals("Test Pack", header.get("name").asString)
        assertEquals(1, header.getAsJsonArray("min_engine_version").get(0).asInt)
        assertEquals(21, header.getAsJsonArray("min_engine_version").get(1).asInt)
        val module = root.getAsJsonArray("modules").get(0).asJsonObject
        assertEquals("resources", module.get("type").asString)
        assertNotEquals(header.get("uuid").asString, module.get("uuid").asString)
        assertTrue(ManifestGenerator.isValidUuid(header.get("uuid").asString))
        assertTrue(ManifestGenerator.isValidUuid(module.get("uuid").asString))
    }

    @Test
    fun manifestFormat3UsesSemverStrings() {
        val project = ProjectInfo(name = "Preview Pack", targetVersion = MinecraftVersion(1, 21, 50))
        val json = ManifestGenerator.generate(project, ManifestFormat.PREVIEW_V3)
        assertNull(StrictJson.check(json))
        val header = JsonParser.parseString(json).asJsonObject.getAsJsonObject("header")
        assertEquals("1.0.0", header.get("version").asString)
        assertEquals("1.21.50", header.get("min_engine_version").asString)
    }

    @Test
    fun strictJsonRejectsTrailingCommasCommentsAndUnquotedKeys() {
        assertNull(StrictJson.check("""{"a": [1, 2, true, null]}"""))
        val trailing = StrictJson.check("""{"a": 1,}""")
        assertNotNull(trailing)
        assertEquals("Trailing comma in object", trailing!!.message)
        assertNotNull(StrictJson.check("""{a: 1}"""))
        assertNotNull(StrictJson.check("""// comment\n{}"""))
        assertNotNull(StrictJson.check("""{"x": 01}"""))
    }

    @Test
    fun pngRoundTripPreservesTransparencyAndPixels() {
        val w = 17; val h = 13
        val pixels = IntArray(w * h) { i ->
            ImageMath.argb((i * 7) % 256, (i * 13) % 256, (i * 29) % 256, (i * 41) % 256)
        }
        val encoded = PngCodec.encode(pixels, w, h)
        val decoded = PngCodec.decode(encoded)
        assertEquals(w, decoded.width)
        assertEquals(h, decoded.height)
        assertArrayEquals(pixels, decoded.pixels)
    }

    @Test(expected = IllegalArgumentException::class)
    fun pngRejectsCorruptedCrc() {
        val bytes = solidPng(4, 4, -0x1000000).copyOf()
        bytes[bytes.size - 6] = (bytes[bytes.size - 6] + 1).toByte()
        PngCodec.decode(bytes)
    }

    @Test
    fun imageOperationsAreCorrect() {
        val pixels = IntArray(4 * 4) { 0 }
        assertTrue(ImageMath.drawBrush(pixels, 4, 4, 2, 2, 1, -0x1000000))
        assertEquals(-0x1000000, pixels[2 * 4 + 2])
        assertEquals(0, ImageMath.alpha(pixels[0]))
        val magenta = ImageMath.argb(255, 255, 0, 255)
        assertTrue(ImageMath.floodFill(pixels, 4, 4, 0, 0, magenta))
        assertEquals(magenta, pixels[0])
        val (rot, rw, rh) = ImageMath.rotate90(pixels, 4, 4, true)
        assertEquals(4, rw); assertEquals(4, rh)
        val (cw, ch, cw2) = ImageMath.crop(pixels, 4, 4, 1, 1, 3, 3)
        assertEquals(2, cw2); assertEquals(2, ch); assertEquals(4, cw.size)
    }

    @Test
    fun equirectangularToCubemapProducesSixEqualSquareFaces() {
        val srcW = 32; val srcH = 16
        val pixels = IntArray(srcW * srcH) { i ->
            ImageMath.argb(255, (i * 5) % 256, (i * 11) % 256, 120)
        }
        val faces = ImageMath.equirectToCubemap(pixels, srcW, srcH, 8)
        assertEquals(6, faces.size)
        faces.forEach { assertEquals(64, it.size) }
        val stats = ImageMath.analyzeColors(faces[0], 1, 8)
        assertTrue(stats.averageRgb != 0)
    }

    @Test
    fun fullPackBuildArchiveRoundTripAndValidation() {
        val root = tempDir("bfs-build")
        val project = ProjectInfo(name = "Sky & Stone", targetVersion = MinecraftVersion(1, 21, 0))
        val projectDir = File(root, "project").apply { mkdirs() }
        File(projectDir, "assets/textures/blocks").mkdirs()
        File(projectDir, "assets/textures/items").mkdirs()
        File(projectDir, "assets/textures/environment/overworld_cubemap").mkdirs()
        File(projectDir, "assets/textures/blocks/stone.png").writeBytes(solidPng(16, 16, ImageMath.argb(255, 128, 128, 128)))
        File(projectDir, "assets/textures/items/diamond_sword.png").writeBytes(solidPng(16, 16, ImageMath.argb(255, 80, 220, 240)))
        for (i in 0..5) {
            File(projectDir, "assets/textures/environment/overworld_cubemap/cubemap_$i.png")
                .writeBytes(solidPng(16, 16, ImageMath.argb(255, 30, 40, 120 + i * 10)))
        }
        File(projectDir, "pack_icon.png").writeBytes(solidPng(64, 64, ImageMath.argb(255, 30, 210, 230)))
        val itemJson = DefinitionStore.registerItemTexture(
            DefinitionStore.initialContent("textures/item_texture.json", project.name),
            "diamond_sword", "textures/items/diamond_sword"
        )
        DefinitionStore.save(projectDir, "textures/item_texture.json", itemJson)
        DefinitionStore.mergeIntoAssets(projectDir)

        val buildDir = File(root, "build")
        val result = PackBuilder.build(projectDir, project, buildDir)
        assertTrue(result.files.contains("manifest.json"))
        assertTrue(result.files.contains("textures/blocks/stone.png"))
        assertTrue(result.files.contains("textures/item_texture.json"))
        assertTrue(result.files.contains("pack_icon.png"))

        val report = PackValidator.validate(buildDir)
        assertTrue("Expected valid pack, got: ${report.issues}", report.isValid)

        val archive = File(root, "export.mcpack")
        ArchiveUtil.writeZip(archive, buildDir)
        val extractDir = File(root, "extracted")
        ArchiveUtil.extractAll(archive, extractDir)
        val roundTrip = PackValidator.validate(extractDir)
        assertTrue("Round-trip pack invalid: ${roundTrip.issues}", roundTrip.isValid)

        val imported = PackImporter.importArchive(archive, File(root, "imported"))
        assertEquals("Sky & Stone", imported.name)
        assertTrue(imported.assets.any { it.relativePath == "textures/items/diamond_sword.png" })
        assertTrue(imported.assets.any { it.category == com.bedrockforge.engine.model.AssetCategory.SKY })
    }

    @Test
    fun validatorCatchesInvalidJsonDuplicateUuidsMissingImagesAndBrokenRefs() {
        val root = tempDir("bfs-validate")
        root.mkdirs()
        File(root, "manifest.json").writeText("""{"format_version": 2, "header": {"name": "Bad", "uuid": "11111111-1111-1111-1111-111111111111", "version": [1,0,0], "min_engine_version": [1,21,0]}, "modules": [{"type": "resources", "uuid": "11111111-1111-1111-1111-111111111111", "version": [1,0,0]}]}""")
        File(root, "textures/items").mkdirs()
        File(root, "sounds").mkdirs()
        File(root, "textures/item_texture.json").writeText("""{"texture_name": "atlas.items", "texture_data": {"foo": {"textures": "textures/items/missing"},},}""")
        File(root, "textures/items/corrupt.png").writeText("not a png")
        File(root, "sounds/bad.mp3").writeBytes(byteArrayOf(1, 2, 3))
        val report = PackValidator.validate(root)
        val codes = report.issues.map { it.code }
        assertTrue(codes.contains("DUPLICATE_UUID"))
        assertTrue(codes.contains("INVALID_JSON"))
        assertTrue(codes.contains("CORRUPT_IMAGE"))
        assertTrue(codes.contains("UNSUPPORTED_AUDIO_FORMAT"))
        assertFalse(report.isValid)
    }

    @Test
    fun packBuilderNeverSilentlyOverwrites() {
        val root = tempDir("bfs-conflict")
        val projectDir = File(root, "project").apply { mkdirs() }
        File(projectDir, "assets/textures/items").mkdirs()
        File(projectDir, "assets/textures/items/sword.png").writeBytes(solidPng(4, 4, -0x1000000))
        val out = File(root, "out").apply { mkdirs() }
        File(out, "textures/items/sword.png").parentFile?.mkdirs()
        File(out, "textures/items/sword.png").writeBytes(solidPng(4, 4, ImageMath.argb(255, 0, 0, 255)))
        val project = ProjectInfo(name = "Conflict Test")
        try {
            PackBuilder.build(projectDir, project, out, policy = ConflictPolicy.FAIL)
            fail("Expected conflict exception")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("overwrit"))
        }
    }

    @Test
    fun archiveRejectsZipSlip() {
        assertNull(ArchiveUtil.sanitizePath("../evil.txt"))
        assertNull(ArchiveUtil.sanitizePath("/abs/path.txt"))
        assertNull(ArchiveUtil.sanitizePath("textures/../../evil.png"))
        assertEquals("textures/items/foo.png", ArchiveUtil.sanitizePath("textures\\items\\foo.png"))
    }

    @Test
    fun referenceFingerprintAndCandidateMatchingWork() {
        val random = Random(42)
        val pixels = IntArray(32 * 32) { i ->
            val c = if (i % 8 < 4) ImageMath.argb(255, 40, 120, 200) else ImageMath.argb(255, 50, 130, 210)
            c
        }
        val fp = LocalReferenceAnalyzer.fingerprint(pixels, 32, 32)
        assertTrue(fp.pixelArtScore > 0.5f)
        assertEquals(2, fp.palette.size)
        val candidateSame = IntArray(32 * 32) { random.nextInt() }
        @Suppress("UNUSED_VARIABLE") val unused = candidateSame
        val matches = LocalReferenceAnalyzer.matchCandidates(
            pixels, 32, 32,
            listOf(
                "textures/blocks/diamond_block.png" to pixels,
                "textures/blocks/dirt.png" to IntArray(32 * 32) { ImageMath.argb(255, 134, 96, 67) }
            )
        )
        assertEquals(2, matches.size)
        assertEquals("textures/blocks/diamond_block.png", matches.first().assetPath)
        assertTrue(matches.first().confidence > 0.9f)
        assertFalse(matches.first().verifiedExact)
    }

    @Test
    fun validatorFlagsIncompleteSkyCubemapAndVersionIncompatibility() {
        val root = tempDir("bfs-sky").apply { mkdirs() }
        File(root, "manifest.json").writeText("""{"format_version": 2, "header": {"name": "Sky", "uuid": "22222222-2222-2222-2222-222222222222", "version": [1,0,0], "min_engine_version": [1,15,0]}, "modules": [{"type": "resources", "uuid": "33333333-3333-3333-3333-333333333333", "version": [1,0,0]}]}""")
        File(root, "textures/environment/overworld_cubemap").mkdirs()
        File(root, "textures/environment/overworld_cubemap/cubemap_0.png").writeBytes(solidPng(16, 16, -0x1000000))
        val report = PackValidator.validate(root)
        assertTrue(report.issues.any { it.code == "INCOMPLETE_SKY_CUBEMAP" })
        assertTrue(report.issues.any { it.code == "VERSION_INCOMPATIBLE" })
        assertTrue(report.errors.any { it.severity == Severity.ERROR })
    }
}
