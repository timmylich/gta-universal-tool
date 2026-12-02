# Changelog

## 0.2.5

- Adapting from PC keeps the texture properties: a replaced texture keeps its format (DXT1, DXT5, RGBA8888, ...),
  mip levels, alphamode, camnorm and its other attributes; a new one takes the format and mip levels of the PC
  texture. The format changes only when the new picture has alpha it cannot hold (DXT1 with soft alpha → DXT5,
  RGB565 with alpha → RGBA4444). Settings chosen explicitly in the import options still win.

## 0.2.4

- Update dialog: "Download APK" downloads with the system download manager (progress in the notification) and
  opens the installer when done. Opening the link in a browser could hang at 100% on GitHub's redirect.
- Retexture works like on PC: every model shows what its own TXD (or its parent) holds, models of other TXDs do not
  change. The tool reads the .ide files and all game models to know which model takes a texture from which TXD, and
  writes per-TXD copies the way the game really looks them up (`hassibling`, exact spelling). Before, part of the
  copies were ignored by the game and shared textures changed on models outside the pack.
- Retexture also installs the models (.dff) of the pack; models identical to the game's are skipped. Textures new in
  the pack that a model uses are added automatically.
- Textures of most mobile models were not recognised (non-standard chunk sizes); models with a UV animation lost
  everything after it when adapted.
- Adapt: leaving the screen or changing the files during the analysis no longer shows "The coroutine scope left the
  composition".

## 0.2.3

- The GitHub APK is now `GTA-Universal-Tool-vX-github.apk`, so it is listed before the `-store` one and the
  update dialog of 0.2.1 downloads the right file.

## 0.2.2

- Two APKs per release: the GitHub one checks for updates; `-store` (for app stores and F-Droid) has no update
  check and no internet permission. Same package and signing key, so they update each other.
- The update dialog downloads the GitHub APK, never the store one.
- New store screenshots and wide promo pictures in four languages; refreshed store descriptions.

## 0.2.1

- Update check: at start the app asks GitHub for the latest release; if it is newer, a dialog offers to open
  the release page or to remind again in 3 days. Only for installs from an APK file: store installs are
  updated by the store. Needs the internet permission (nothing is sent, see docs/PRIVACY.md).
- "Check for updates" in Settings (APK installs only).
- Backups screen (Settings → Backups): restore the original of a changed file, or delete its copy. A texdb's four
  files and an audio pack's .osw + .idx are restored together.
- Audio: leaving a pack with unapplied replacements asks first; added tracks can be removed before applying.
- IMG: "replaced" message after replacing an entry with a file.
- New screenshots.

## 0.2.0

- The app is now native (Kotlin + Jetpack Compose) instead of React Native: about 1.3 MB instead of ~38 MB,
  faster start and lists. Settings carry over.
- Retexture rewritten for whole-map packs: textures go where the game looks for them per TXD
  ("name_txd" copies and aliases in the cache), identical pictures are stored once, unchanged textures are
  skipped, a whole folder of .txd files (subfolders included) can be added at once.
- Import: "Max size → As replaced" never makes a texture bigger than the one it replaces.
- Aliases show the preview and the name of the texture they point to.
- File browser: select all files in a folder.
- In-app guide; Spanish and Indonesian translations; README in Russian, English, Spanish and Indonesian.
- Fixed: the file browser opened under the texture details sheet.
- Note: 0.1.0 builds signed with the debug key must be uninstalled once before installing 0.2.0.

## 0.1.0 — first release

- Texture databases (texdb): browse with previews, import PNG/JPG (DXT1, DXT5, RGBA8888, RGB565, RGBA4444,
  mipmaps, RLE), edit attributes, export, delete, rebuild `.dat`.
- IMG archives: add/replace (case-insensitive), replace an entry with any file, export, delete, rebuild.
- Audio packs (`.osw`): listen, export, replace and append mp3.
- Mod adaptation: several `.dff` + `.txd` at once with unique texture names; retexture mode.
- Backups of every game file before its first change.
