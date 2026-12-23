# Bedrock Forge Studio (0.2.0)

Android app for building Minecraft Bedrock resource packs from your own assets.
No permissions, no account, no network.

## Build status
GitHub Actions compiles the app and passes the `:core` unit tests.
The app has not yet been run or tested on a device, and the Android layer has no tests.

## Get the APK from a phone
Open the Actions tab, pick the newest successful "Build APK" run, download the
`BedrockForgeStudio-debug` artifact and unzip it.
Each CI build is signed with a new debug key, so Android may require uninstalling the old
version first, which deletes its projects. Use Backup ZIP beforehand.

## Screenshot to Pack
Shot tab: choose a screenshot, drag the four dots onto a block face, pick the block, Add,
then Make my pack. Textures are 16x16 approximations: game lighting and compression stay in
them, and you mark the blocks yourself (no automatic recognition).

## Build on a computer
Open the folder in Android Studio (JDK 17, Android SDK 35), or run
`./gradlew :core:test :app:assembleDebug`.
APK: `app/build/outputs/apk/debug/app-debug.apk`

## Install and test
Open the APK on the phone and allow installs from that app when asked (Android 8+).
1. New pack, name it, engine 1.26.0.
2. Library > Import files: pick a PNG. Library > Import pack: pick a .mcpack.
3. Project > Add assets, then tap a file to set its path, e.g. `textures/blocks/stone.png`.
4. Set icon, Validate, Export .mcpack.
5. Open the exported file with Minecraft, then enable the pack under Global Resources.
6. Open .mcpack on the dashboard with the exported file; the name and files should return.
7. Add a second file at the same path and check Rename / Replace / Skip.

8. Library > an image > Edit pixels. Draw, undo, fill, crop, Save copy.
9. Sky > Calibration sky > Add to a project, export, and check in game (below).

## Check the sky face order
The face order (0 south, 1 east, 2 north, 3 west, 4 up, 5 down) comes from a third-party
guide, and top/bottom rotation is an assumption. Export the calibration sky, look around
in a world (not with Vibrant Visuals) and note which number you see in each direction and
where the white bar is. On the side faces the bar should be at the top. Looking up while
facing south, it should be on the north side; looking down, on the south side.

## Done
- Projects, asset library, open existing pack, conflict handling, validation, .mcpack
  export, backup ZIP.
- Pixel editor: brush, eraser, fill, picker, swatches and hex colour, rectangle select,
  crop, resize, rotate, flip, undo/redo, pinch zoom and pan, grid, PNG/JPG export.
  Up to 512x512.
- Sky: 2:1 panorama to six faces, drag-to-look preview, library cubemap preview.
- Reference (on device): colour palette and statistics of a screenshot or area, similarity
  ranking against library item/block textures, saved profiles that can be applied to
  any project.
- Motion: intro, spring press, screen transitions, export tick, haptics, three accent
  themes, reduce-motion switch.

## Not done
- No AI provider support: no object recognition, texture generation, outpainting or
  screenshot-to-pack reconstruction.
- World Blueprint mode and structure export.
- Reference Profiles store one screenshot and textures only (no corrections, versions,
  sky settings or side-by-side compare).
- Editor: no moving/copying a selection, no WebP export (WebP import works; packs need PNG).
- Sky: no per-face replace screen, no Vibrant Visuals cubemap JSON, no outpainting.
- Item/Block Studios (atlas tools, blocks.json, block preview, attachables), UI Studio,
  Sound Studio and sound_definitions generation.
- Selective extraction, behavior packs, .mcaddon, auto repair, templates.
- Shared-element transitions, animated project previews, nested-scroll effects.
- Validation is structural only, not proof of compatibility.
- No tests for the Android layer. Not profiled on low-memory devices.
