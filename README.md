# Bedrock Forge Studio

An offline-first Android application for creating Minecraft Bedrock resource packs: import real assets, edit pixel art, compose manifests, validate structure, and export `.mcpack` / `.mcaddon` / backup ZIP files.

Built with **Kotlin + Jetpack Compose + Material 3 + Coroutines**, with a pure-JVM `:engine` module for pack composition, manifest generation, PNG codec, image math, validation, and archive handling.

---

## Build instructions

### Requirements
- Android Studio Ladybug+ (or Gradle 8.9+ / JDK 17)
- Android SDK platform 36 and build-tools 36.0.0 (AGP 8.9.1, `compileSdk = 36`, `minSdk = 26`, `targetSdk = 36`)
- Internet access on first Gradle sync to resolve dependencies

### From Android Studio
1. Open this folder as a Gradle project.
2. Let Gradle sync (first sync downloads Compose, Material 3, Room, Gson, JUnit).
3. Run **app** on an Android 8.0+ device or emulator.
4. To build an APK: `Build > Build Bundle(s)/APK(s) > Build APK(s)`.

### From command line
```bash
./gradlew :engine:test        # 23 JVM unit tests (pack engine, manifests, PNG, archives, validation)
./gradlew :app:assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease
```

`local.properties` is machine-specific and ignored by VCS; set `sdk.dir` to your Android SDK path. On restricted PRoot/container environments where the Maven AAPT2 daemon cannot start, add `android.aapt2FromMavenOverride=<SDK>/build-tools/36.0.0/aapt2` to `gradle.properties`.

---

## Screenshot to Pack
Shot tab: choose a screenshot, drag four dots around a block face or item, name it, Add,
then Make my pack. Textures are approximations (game lighting stays in them). Nothing is
recognised automatically.

## Architecture (modular)

| Module / Package | Responsibility |
| --- | --- |
| `:engine` (`com.bedrockforge.engine.*`) | Pure JVM: strict JSON parser, `ManifestGenerator`, `PackBuilder`, `DefinitionStore`, `ArchiveUtil`, `PackImporter`, `PngCodec`, `ImageMath`, `PackValidator`, `VersionCompatibility`, `SkyFormats`, reference/profile models and local analyzer |
| `core` (app) | `ProjectRepository`, `AssetLibraryRepository`, `ReferenceRepository`, `SettingsStore`, `ImageCodec` (Android Bitmap bridge), `DocumentPicker` (SAF + MediaStore Downloads), `Exporter`, `Haptics`, `OpenAiCompatibleProvider` |
| `ui/theme` | ColorOS-inspired original dark design system: 4 accent themes, spring motion (`springPress`), animated glow gradient background, reduced-motion support |
| `ui/dashboard`, `ui/projects` | Animated splash, dashboard, project dashboard/create/export/definition editors |
| `ui/library` | Global asset library, pack indexing/extraction with licence/attribution preservation |
| `ui/studios` | Sky, Item, Block, Texture Editor, UI/HUD, Sound, Reference-to-Pack AI |
| `ui/validation`, `ui/settings` | Validation report + safe auto-repair, settings & version compatibility matrix |

All project data is stored in app-private storage (`filesDir/bfs`); no account, cloud service, or unrestricted storage permission is required. Imports and exports use the Android Storage Access Framework (document picker) and MediaStore Downloads.

---

## Implemented features

- **Project dashboard**: multiple independent projects, create/open/delete, pack type (resource / add-on / behavior), target Bedrock version, project icon, asset count, export status, animated cards, templates.
- **Asset library**: import individual PNG/JPG/WebP/OGG/WAV, import whole `.mcpack`/`.mcaddon`/ZIP, index & extract selected assets preserving attribution/licence, search, category filters, preview, rename, delete, copy into projects.
- **Sky Studio**: 6-face `textures/environment/overworld_cubemap/cubemap_0..5.png`, per-face import/replace, equirectangular (2:1) panorama → six oriented cubemap faces at 64/128/256/512, rotatable 360° interior cubemap viewer, ordinary-screenshot sky approximation (clearly labeled), sun/moon/stars/clouds, version compatibility panel.
- **Item Studio**: import item textures, auto-register `textures/item_texture.json`, inventory-background preview, category heuristics, JSON editor, explicit warning/dependency checklist for custom items & attachables (requires a behavior pack).
- **Block Studio**: import block textures, register `textures/terrain_texture.json` and `blocks.json`, textured 3D cube preview (top/side/bottom), missing terrain reference detection, JSON editors.
- **Texture Editor**: real pixel buffer editing with brush, eraser, fill bucket, eyedropper, rectangular selection, crop, nearest-neighbour resize, rotate, flip, undo/redo (30 steps), alpha/color palette, transparency checkerboard, pixel grid, pinch-zoom/pan, PNG/JPG/WebP import & export, save directly into project.
- **UI & HUD Studio**: import UI textures, HUD preview with hotbar/crosshair textures, `_ui_defs.json` editor, clear separation of texture-only swaps vs JSON UI systems.
- **Sound Studio**: OGG/WAV header validation, MediaPlayer preview, auto-register `sounds/sound_definitions.json`, JSON editor.
- **Pack composition**: generated unique UUIDs, format 2 (stable) or format 3 (preview/SemVer) manifests, add-on RP+BP split with dependency linking, automatic definition merging with conflict policies (FAIL / RENAME / REPLACE; never silently overwrites), `.mcpack`, `.mcaddon`, and project backup ZIP export via SAF or Downloads, optional "open with Minecraft" via `ACTION_VIEW`.
- **Advanced validator**: strict JSON syntax with line/column, manifest structure, duplicate/zero/invalid UUIDs, broken atlas/blocks/sound references, missing/corrupt PNGs, cubemap completeness/resolution, unsupported audio/texture formats, version incompatibilities, severity + file + suggested fix + safe auto-repair.
- **Reference-to-Pack AI Studio**:
  - Local offline screenshot analysis: visual fingerprint (palette, brightness, contrast, saturation, pixel-art score, edge density), sky/HUD region heuristics.
  - Original asset recovery: index a source pack, select a custom drag crop or region, compare against indexed textures with confidence indicators (explicitly heuristic/unverified).
  - Sky reconstruction: 2:1 panorama → cubemap, or approximation from an ordinary screenshot with warnings and comparison context.
  - Editable reconstruction plan: approve/reject/remove items, apply approved items to a project with conflict-safe paths, then validate before export.
  - Persistent Reference Profiles & World Blueprints (separate from resource packs; blueprint JSON export).
  - Optional external AI: OpenAI-compatible vision/texture-generation provider configured by the user at runtime (endpoint/model/key stored locally, no bundled keys, no fake AI responses).

---

## Automated tests

23 JUnit 4 tests in `engine/src/test` cover:
- Manifest generation (format 2 and 3, distinct valid UUIDs, add-on dependency manifests)
- Strict JSON rejection of invalid syntax with line/column reporting
- Lossless PNG encode/decode round-trip with transparency and corrupted-CRC rejection
- Image operations, equirectangular→cubemap conversion and screenshot approximation
- Full pack build → ZIP export → extraction → validation → pack import round-trip
- Conflict policies (FAIL throws, RENAME preserves existing files)
- Validator detection of invalid JSON, duplicate UUIDs, corrupt images, unsupported audio, incomplete sky cubemap, version incompatibility
- Safe auto-repair of missing manifest name/modules/atlas data
- Zip-slip protection and corrupt archive handling
- Local reference fingerprint and candidate matching

All 23 tests pass on the built project (`gradle :engine:test`).

---

## Installing and testing on Android

1. Copy `app/build/outputs/apk/debug/app-debug.apk` to your phone (USB, file transfer, or a local HTTP server).
2. On the phone, allow installation of unknown apps for your file manager/browser, then open the APK and install.
3. Launch **Bedrock Forge Studio**.
4. Suggested smoke test:
   - Tap **Create New Pack**, name it, choose **Resource Pack** and target `1.21.0`.
   - Open **Sky Studio** → import six square PNGs (or a 2:1 panorama) and drag the 360° preview.
   - Open **Item Studio** / **Block Studio** → import a 16×16 or 32×32 PNG and check the generated `item_texture.json` / `terrain_texture.json`.
   - Open **Texture Editor** on any imported PNG → paint, undo/redo, save.
   - Open **Pack Validator** → fix any reported issues (e.g. incomplete cubemap).
   - Tap **Export** → choose **Save to Downloads** (guarantees exact `.mcpack` extension) or **Choose Save Location (SAF)**.
   - Open the exported `.mcpack` with Minecraft Bedrock if Android offers the file association.
5. Test imports of corrupted files and invalid JSON in **Asset Library** / **Json Editor** to see explicit errors rather than silent failures.

---

## Honest limitations / remaining work

- **No bundled AI models or API keys.** Advanced vision and image generation require a user-configured OpenAI-compatible endpoint (internet + own credentials). Local analysis is heuristic pixel/color statistics, not semantic object detection.
- **Screenshot sky reconstruction from ordinary photos is an approximation**, not a true 360° environment; panorama input (2:1 equirectangular) is required for accurate cubemap faces.
- **Custom items/attachables and complex JSON UI layouts cannot be produced by textures alone**; the app identifies required behavior-pack files and lets you edit JSON, but does not synthesize full item behavior trees, models, or animations.
- **No World Blueprint `.mcstructure` export yet**; blueprints are saved and exported as JSON guides only.
- **Sound playback** uses Android `MediaPlayer` (supports OGG/WAV); MP3 is intentionally rejected for pack export because Bedrock resource packs expect OGG/WAV.
- **Room is declared but metadata is currently persisted as JSON files** in project directories (portable and visible for debugging); migrating metadata to Room is a future refinement.
- **Large-image memory**: decoded bitmaps are capped (2048px for editor/library, 4096px for panoramas, 32M pixels for `PngCodec`), with streaming ZIP extraction limits (64MB per entry / 512MB total).
