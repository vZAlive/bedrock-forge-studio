package forge.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import forge.core.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID

enum class Conflict { RENAME, REPLACE, SKIP }

data class Profile(val id: String, val name: String, val palette: List<Int>, val assetIds: List<Long>, val screenshot: File)

class Repository(private val context: Context) {
    private val db = ForgeDb.get(context)
    val dao = db.dao()
    private val library = File(context.filesDir, "library").apply { mkdirs() }
    private val limits = Limits()

    fun file(asset: Asset) = File(library, asset.stored)

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"

    private fun openUri(uri: Uri) = context.contentResolver.openInputStream(uri) ?: error("Cannot open the selected file")

    private suspend fun store(source: File, name: String, path: String?, from: String, attribution: String): Long {
        val stored = UUID.randomUUID().toString()
        source.copyTo(File(library, stored))
        return dao.insert(Asset(
            name = name, category = PackPaths.categorize(path ?: name).name, stored = stored,
            size = source.length(), source = from, attribution = attribution, originalPath = path
        ))
    }

    /** Copies one picked file into the library. */
    suspend fun importFile(uri: Uri) {
        val name = displayName(uri)
        val temp = File.createTempFile("one", null, context.cacheDir)
        try {
            openUri(uri).use { input ->
                temp.outputStream().use { out ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= limits.maxFileBytes) { "$name is larger than 64 MB" }
                        out.write(buffer, 0, n)
                    }
                }
            }
            store(temp, name, null, "File: $name", "")
        } finally {
            temp.delete()
        }
    }

    private fun attributionOf(pack: FoundPack): String = buildString {
        pack.info?.baseManifest?.let { text ->
            val meta = Json.asObject(Json.parseObject(text)["metadata"])
            if (meta != null) append("Manifest metadata:\n").append(Json.write(meta)).append('\n')
        }
        pack.files.filter { PackPaths.categorize(it.path) == AssetCategory.DOCUMENT && it.size < 100_000 }
            .forEach { append("--- ${it.path} ---\n").append(it.file.readText()).append('\n') }
    }.take(200_000)

    /** Imports every file of a pack archive into the library, keeping paths and licence text. */
    suspend fun importPackToLibrary(uri: Uri): String {
        val name = displayName(uri)
        val dir = File(context.cacheDir, "import-" + UUID.randomUUID())
        try {
            val packs = openUri(uri).use { s -> Archive.findPacks(Archive.extract(s, dir, limits)) }
            require(packs.isNotEmpty()) { "No resource pack found (behavior and skin packs are not supported)" }
            var count = 0
            db.withTransaction {
                for (pack in packs) {
                    val credit = attributionOf(pack)
                    for (f in pack.files) {
                        if (f.path == "manifest.json") continue
                        store(f.file, f.path.substringAfterLast('/'), f.path, "Pack: $name", credit)
                        count++
                    }
                }
            }
            return "Imported $count assets from $name"
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Creates an editable project from an existing resource pack. */
    suspend fun openPack(uri: Uri): Long {
        val name = displayName(uri)
        val dir = File(context.cacheDir, "import-" + UUID.randomUUID())
        try {
            val packs = openUri(uri).use { s -> Archive.findPacks(Archive.extract(s, dir, limits)) }
            val pack = packs.singleOrNull { it.info != null }
                ?: error("Expected exactly one resource pack with a valid manifest.json, found ${packs.count { it.info != null }}")
            val info = pack.info!!
            return db.withTransaction {
                val id = dao.insert(Project(
                    name = info.name, description = info.description, engine = info.minEngine.toString(),
                    version = info.version.nextPatch().toString(), headerUuid = info.headerUuid,
                    moduleUuid = info.moduleUuid, baseManifest = info.baseManifest
                ))
                val credit = attributionOf(pack)
                for (f in pack.files) {
                    if (f.path == "manifest.json") continue
                    val asset = store(f.file, f.path.substringAfterLast('/'), f.path, "Pack: $name", credit)
                    dao.insert(Entry(projectId = id, assetId = asset, path = f.path))
                }
                id
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    suspend fun createProject(name: String, description: String, engine: String): Long {
        val info = PackInfo(name, description)
        return dao.insert(Project(name = name, description = description, engine = engine,
            version = info.version.toString(), headerUuid = info.headerUuid, moduleUuid = info.moduleUuid))
    }

    suspend fun touch(projectId: Long) {
        dao.project(projectId)?.let { dao.update(it.copy(modified = System.currentTimeMillis(), exported = null)) }
    }

    /** Returns false when the asset was skipped because of an existing file. */
    suspend fun addToProject(projectId: Long, asset: Asset, path: String, conflict: Conflict): Boolean {
        var target = requireNotNull(PackPaths.normalize(path)) { "Invalid pack path: $path" }
        require(!target.equals("manifest.json", true)) { "manifest.json is generated by the app" }
        val added = db.withTransaction {
            val entries = dao.entriesNow(projectId)
            val clash = entries.firstOrNull { it.entry.path.equals(target, true) }
            if (clash != null) when (conflict) {
                Conflict.SKIP -> return@withTransaction false
                Conflict.REPLACE -> dao.delete(clash.entry)
                Conflict.RENAME -> target = PackPaths.uniquePath(target, entries.map { it.entry.path })
            }
            dao.insert(Entry(projectId = projectId, assetId = asset.id, path = target))
            true
        }
        if (added) touch(projectId)
        return added
    }

    /** The icon is decoded at a reduced size and saved as a 256x256 PNG. */
    suspend fun setIcon(projectId: Long, uri: Uri) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openUri(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0) { "That file is not a readable image" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 256) sample *= 2
        val bitmap = openUri(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not decode the image")
        val temp = File.createTempFile("icon", ".png", context.cacheDir)
        try {
            val pixelArt = bounds.outWidth <= 64
            temp.outputStream().use {
                Bitmap.createScaledBitmap(bitmap, 256, 256, !pixelArt).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            val id = store(temp, "pack_icon.png", "pack_icon.png", "Project icon", "")
            val asset = Asset(id = id, name = "", category = "", stored = "", size = 0, source = "")
            addToProject(projectId, asset, "pack_icon.png", Conflict.REPLACE)
        } finally {
            temp.delete()
        }
    }

    private suspend fun compose(projectId: Long): List<PackFile> {
        val p = dao.project(projectId) ?: error("Project not found")
        val entries = dao.entriesNow(projectId)
        val info = PackInfo(p.name, p.description, p.headerUuid, p.moduleUuid,
            Version.parse(p.version) ?: error("Invalid pack version"),
            Version.parse(p.engine) ?: error("Invalid engine version"), p.baseManifest)
        val files = entries.map { e -> file(e.asset).let { f -> PackFile(e.entry.path, f.length()) { f.inputStream() } } }
        val registrations = entries.filter { it.entry.shortName.isNotBlank() }.map { e ->
            val kind = when {
                e.entry.path.startsWith("textures/items/") -> Registration.Kind.ITEM
                e.entry.path.startsWith("textures/blocks/") -> Registration.Kind.BLOCK
                else -> error("${e.entry.path}: short names only work under textures/items or textures/blocks")
            }
            Registration(kind, e.entry.shortName, e.entry.path)
        }
        return Composer.compose(info, files, registrations)
    }

    suspend fun validate(projectId: Long): List<Issue> = Validator.validate(compose(projectId))

    private fun writeTo(uri: Uri, block: (java.io.OutputStream) -> Unit) =
        (context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write to that location")).use(block)

    /** Validates, builds in the cache, then copies out, so a failed build leaves no half pack. */
    suspend fun buildPack(projectId: Long): File {
        val files = compose(projectId)
        val errors = Validator.validate(files).filter { it.severity == Severity.ERROR }
        require(errors.isEmpty()) { "Fix ${errors.size} validation error(s) first. ${errors.first().file}: ${errors.first().message}" }
        val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val name = dao.project(projectId)!!.name.replace(Regex("[^A-Za-z0-9 _-]"), "_").ifBlank { "pack" }
        val out = File(dir, "$name.mcpack")
        out.outputStream().use { Archive.write(files, it) }
        return out
    }

    suspend fun export(projectId: Long, uri: Uri) {
        val built = buildPack(projectId)
        writeTo(uri) { out -> built.inputStream().use { it.copyTo(out) } }
        dao.project(projectId)?.let { dao.update(it.copy(exported = System.currentTimeMillis())) }
    }

    /** Backup keeps every project file, valid or not, plus attribution notes. */
    suspend fun backup(projectId: Long, uri: Uri) {
        val entries = dao.entriesNow(projectId)
        val files = compose(projectId).toMutableList()
        val credits = entries.map { it.asset.attribution }.filter { it.isNotBlank() }.distinct()
        if (credits.isNotEmpty()) files.add(PackFile.ofText("forge_attribution.txt", credits.joinToString("\n\n")))
        writeTo(uri) { Archive.write(files, it) }
    }

    fun exportAsset(asset: Asset, uri: Uri) = writeTo(uri) { out -> file(asset).inputStream().use { it.copyTo(out) } }

    suspend fun rename(asset: Asset, name: String) {
        require(name.isNotBlank() && '/' !in name && '\\' !in name) { "Invalid name" }
        dao.update(asset.copy(name = name.trim()))
    }

    suspend fun delete(asset: Asset) {
        val uses = dao.uses(asset.id)
        require(uses == 0) { "Used in $uses project file(s). Remove those first." }
        dao.delete(asset)
        file(asset).delete()
    }

    // ---- images, sky and reference studio ----

    private fun <T> withTemp(suffix: String, block: (File) -> T): T {
        val temp = File.createTempFile("work", suffix, context.cacheDir)
        try { return block(temp) } finally { temp.delete() }
    }

    private fun copyToTemp(uri: Uri, temp: File) =
        openUri(uri).use { input -> temp.outputStream().use { input.copyTo(it) } }

    fun loadScreenshot(uri: Uri): Pixels = withTemp(".img") { copyToTemp(uri, it); Bitmaps.load(it, 1600, true) }

    fun exportImage(image: Pixels, uri: Uri, format: Bitmap.CompressFormat) =
        writeTo(uri) { Bitmaps.write(image, format, it) }

    suspend fun saveImage(image: Pixels, original: Asset) {
        val temp = File.createTempFile("edit", ".png", context.cacheDir)
        try {
            temp.outputStream().use { Bitmaps.write(image, Bitmap.CompressFormat.PNG, it) }
            val path = original.originalPath?.let { it.substringBeforeLast('.') + ".png" }
            store(temp, original.name.substringBeforeLast('.') + ".png", path, "Edited from ${original.name}", original.attribution)
        } finally {
            temp.delete()
        }
    }

    /** Returns the six faces and the (possibly downsampled) source. */
    fun skyFromPanorama(uri: Uri, size: Int): Pair<List<Pixels>, Pixels> = withTemp(".img") { temp ->
        copyToTemp(uri, temp)
        val source = Bitmaps.load(temp, if (size > 512) 4096 else 2048, true)
        val ratio = source.width.toDouble() / source.height
        require(ratio in 1.9..2.1) { "A 360 panorama must be 2:1. This image is ${source.width}x${source.height}." }
        (0..5).map { Sky.faceFromPanorama(source, it, size) } to source
    }

    /** Newest library asset for each of cubemap_0..5. */
    suspend fun skyFromLibrary(): List<Pixels> {
        val all = dao.assets().first()
        return (0..5).map { i ->
            val asset = all.firstOrNull { PackPaths.baseName(it.originalPath ?: it.name).equals("cubemap_$i", true) }
                ?: error("The library has no cubemap_$i image")
            Bitmaps.load(file(asset), 1024, true)
        }
    }

    suspend fun addSky(projectId: Long, faces: List<Pixels>, replace: Boolean): String {
        if (!replace) {
            val used = dao.entriesNow(projectId).map { it.entry.path.lowercase() }.toSet()
            require((0..5).none { Sky.facePath(it) in used }) { "This project already has sky faces. Turn on Replace to overwrite them." }
        }
        faces.forEachIndexed { i, face ->
            val temp = File.createTempFile("sky", ".png", context.cacheDir)
            try {
                temp.outputStream().use { Bitmaps.write(face, Bitmap.CompressFormat.PNG, it) }
                val id = store(temp, "cubemap_$i.png", Sky.facePath(i), "Sky Studio", "")
                addToProject(projectId, Asset(id = id, name = "", category = "", stored = "", size = 0, source = ""),
                    Sky.facePath(i), Conflict.REPLACE)
            } finally {
                temp.delete()
            }
        }
        return "Sky added"
    }

    suspend fun match(region: Pixels): List<Match> = dao.assets().first()
        .filter { it.category == AssetCategory.ITEM.name || it.category == AssetCategory.BLOCK.name }
        .mapNotNull { a -> runCatching { Match(a, Reference.similarity(region, Bitmaps.load(file(a), 256, true))) }.getOrNull() }
        .sortedByDescending { it.score }.take(8)

    private val profileDir = File(context.filesDir, "profiles").apply { mkdirs() }

    fun saveProfile(name: String, style: Style, assetIds: Set<Long>, screenshot: Pixels) {
        val id = UUID.randomUUID().toString()
        File(profileDir, "$id.png").outputStream().use { Bitmaps.write(screenshot, Bitmap.CompressFormat.PNG, it) }
        File(profileDir, "$id.json").writeText(Json.write(linkedMapOf(
            "name" to name, "palette" to style.palette, "assets" to assetIds.toList(),
            "brightness" to style.brightness, "saturation" to style.saturation, "contrast" to style.contrast
        )))
    }

    fun profiles(): List<Profile> = (profileDir.listFiles { f -> f.extension == "json" } ?: emptyArray())
        .sortedByDescending { it.lastModified() }
        .map { f ->
            val json = Json.parseObject(f.readText())
            fun numbers(key: String) = Json.asList(json[key]).orEmpty().map { it as Long }
            Profile(f.nameWithoutExtension, json["name"] as String, numbers("palette").map { it.toInt() },
                numbers("assets"), File(profileDir, f.nameWithoutExtension + ".png"))
        }

    fun deleteProfile(profile: Profile) {
        File(profileDir, profile.id + ".json").delete()
        profile.screenshot.delete()
    }

    suspend fun applyProfile(profile: Profile, projectId: Long): String {
        val assets = dao.assets().first().filter { it.id in profile.assetIds }
        var added = 0
        for (a in assets) {
            val path = a.originalPath ?: PackPaths.suggestedPath(a.name, AssetCategory.valueOf(a.category))
            if (addToProject(projectId, a, path, Conflict.SKIP)) added++
        }
        val missing = profile.assetIds.size - assets.size
        return "Added $added, skipped ${assets.size - added}" + if (missing > 0) ", $missing deleted from library" else ""
    }

    suspend fun packFromBlocks(name: String, blocks: Map<BlockTarget, Pixels>): Long {
        require(blocks.isNotEmpty()) { "Add at least one block first" }
        val project = createProject(name, "Made from a screenshot (approximate textures)", "1.26.0")
        for ((block, pixels) in blocks) {
            val temp = File.createTempFile("block", ".png", context.cacheDir)
            try {
                temp.outputStream().use { Bitmaps.write(pixels, Bitmap.CompressFormat.PNG, it) }
                val file = block.path.substringAfterLast('/')
                val id = store(temp, file, block.path, "Screenshot extraction", "")
                addToProject(project, Asset(id = id, name = "", category = "", stored = "", size = 0, source = ""),
                    block.path, Conflict.REPLACE)
            } finally {
                temp.delete()
            }
        }
        return project
    }
}
