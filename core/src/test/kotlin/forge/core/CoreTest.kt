package forge.core

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1)
    private fun image(path: String) = PackFile(path, png.size.toLong()) { ByteArrayInputStream(png) }
    private val info = PackInfo("My \"Pack\"", "line1\nline2")

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }
    private fun extract(b: ByteArray, limits: Limits = Limits()) =
        Archive.extract(ByteArrayInputStream(b), tmp.newFolder(), limits)

    @Test fun jsonRoundTripAndComments() {
        val v = Json.parseObject("""{ // c
            "a": [1, 2.5, true, null, "x\u0041\n"], /* c */ "b": {} }""")
        assertEquals(v, Json.parseObject(Json.write(v)))
    }

    @Test fun invalidJsonIsRejected() {
        for (bad in listOf("", "{", "{\"a\":1,}", "[1 2]", "{'a':1}", "{\"a\":01}", "{} x", "{\"a\":1,\"a\":2}", "\"ab"))
            assertThrows(bad, JsonException::class.java) { Json.parse(bad) }
        assertThrows(JsonException::class.java) { Json.parse("[".repeat(10_000)) }
        assertEquals(2, assertThrows(JsonException::class.java) { Json.parse("{\n  oops }") }.line)
    }

    @Test fun pathsCannotEscape() {
        for (bad in listOf("../a", "a/../../b", "/etc/x", "C:\\x", "a\u0000", ""))
            assertNull(bad, PackPaths.normalize(bad))
        assertEquals("a/b", PackPaths.normalize(".\\a\\\\b"))
    }

    @Test fun categoriesAndUniqueNames() {
        assertEquals(AssetCategory.SKY, PackPaths.categorize("textures/environment/overworld_cubemap/cubemap_0.png"))
        assertEquals(AssetCategory.ITEM, PackPaths.categorize("textures/items/a.png"))
        assertEquals(AssetCategory.DOCUMENT, PackPaths.categorize("LICENSE"))
        assertEquals("a/B_3.png", PackPaths.uniquePath("a/B.png", listOf("a/b.png", "a/b_2.png")))
    }

    @Test fun manifestIsValidWithUniqueUuids() {
        val a = PackInfo("a", ""); val b = PackInfo("a", "")
        assertNotEquals(a.headerUuid, b.headerUuid)
        assertNotEquals(a.headerUuid, a.moduleUuid)
        val read = Manifests.read(Manifests.resource(info))!!
        assertEquals(info.name, read.name)
        assertEquals(info.headerUuid, read.headerUuid)
        assertEquals(Version(1, 26, 0), read.minEngine)
    }

    @Test fun openedManifestKeepsExtraFields() {
        val base = """{"format_version":2,"header":{"name":"o","uuid":"${info.headerUuid}","version":[1,0,0]},
            "modules":[{"type":"resources","uuid":"${info.moduleUuid}","version":[1,0,0]}],
            "subpacks":[{"folder_name":"hd"}],"capabilities":["pbr"]}"""
        val out = Manifests.resource(Manifests.read(base)!!.copy(name = "new"))
        assertTrue("subpacks" in out && "pbr" in out && "\"new\"" in out)
    }

    @Test fun registrationMergesAndNeverOverwrites() {
        val existing = PackFile.ofText("textures/item_texture.json", """{"texture_data":{"old":{"textures":"textures/items/old"}}}""")
        val reg = Registration(Registration.Kind.ITEM, "ruby", "textures/items/ruby.png")
        val out = Composer.compose(info, listOf(existing, image("textures/items/ruby.png")), listOf(reg))
        val text = out.first { it.path == "textures/item_texture.json" }.text()
        assertTrue("\"old\"" in text && "textures/items/ruby\"" in text)
        assertThrows(ConflictException::class.java) {
            Composer.compose(info, listOf(existing), listOf(reg.copy(shortName = "old")))
        }
    }

    @Test fun duplicatePathsAreConflicts() {
        assertThrows(ConflictException::class.java) { Composer.compose(info, listOf(image("a.png"), image("A.png"))) }
    }

    @Test fun exportThenImportRoundTrip() {
        val files = Composer.compose(info, listOf(image("textures/blocks/stone.png"), image("pack_icon.png")))
        val out = ByteArrayOutputStream()
        Archive.write(files, out)
        val pack = Archive.findPacks(extract(out.toByteArray())).single()
        assertEquals(info.headerUuid, pack.info!!.headerUuid)
        assertArrayEquals(png, pack.files.first { it.path == "textures/blocks/stone.png" }.file.readBytes())
        assertTrue(Validator.validate(files).isEmpty())
    }

    @Test fun nestedPackAndBehaviorPackInAddon() {
        val rp = Manifests.resource(info).toByteArray()
        val bp = """{"format_version":2,"header":{"name":"b","uuid":"x","version":[1,0,0]},"modules":[{"type":"data"}]}""".toByteArray()
        val packs = Archive.findPacks(extract(zip("rp/manifest.json" to rp, "rp/textures/a.png" to png, "bp/manifest.json" to bp)))
        assertEquals("rp/", packs.single().root)
        assertTrue(packs.single().files.any { it.path == "textures/a.png" })
    }

    @Test fun hostileAndCorruptArchives() {
        assertThrows(ArchiveException::class.java) { extract(zip("../evil" to png)) }
        assertThrows(ArchiveException::class.java) { extract("not a zip".toByteArray()) }
        assertThrows(ArchiveException::class.java) { extract(zip("a" to ByteArray(5000)), Limits(maxFileBytes = 100)) }
        assertThrows(ArchiveException::class.java) { extract(zip("a" to png, "b" to png), Limits(maxEntries = 1)) }
        assertThrows(ArchiveException::class.java) { extract(zip("a" to png, "b" to png), Limits(maxTotalBytes = 10)) }
        val good = zip("a" to ByteArray(100_000) { (it * 31 % 251).toByte() })
        assertThrows(java.io.IOException::class.java) { extract(good.copyOf(200)) }
    }

    @Test fun validatorFindsProblems() {
        val issues = Validator.validate(listOf(
            PackFile.ofText("manifest.json", """{"format_version":1,"header":{"uuid":"nope"},"modules":[]}"""),
            PackFile.ofText("textures/terrain_texture.json", """{"texture_data":{"x":{"textures":["textures/blocks/gone"]}}}"""),
            PackFile.ofText("bad.json", "{"),
            PackFile.ofText("fake.png", "hello"),
            PackFile.ofText("a.webp", "x")
        ))
        val all = issues.joinToString { it.message }
        for (part in listOf("format_version", "UUID", "resources module", "Invalid JSON", "Not a real PNG", ".webp", "textures/blocks/gone"))
            assertTrue(part, part in all)
    }
}
