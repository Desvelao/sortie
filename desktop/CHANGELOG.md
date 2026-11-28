# Changelog

All notable changes to the desktop app are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/). The version is shared with the Android app (`../VERSION`): a user-visible
change that also applies to Android must be recorded in `../android/CHANGELOG.md` too.

## [Unreleased]

## [0.1.0] - 2026-11-28

### Added
- Keyboard-driven sorting of the files of a folder with tags, copying them into folders built from templates.
- Profiles as YAML files: variables extracted from the file name, folder, metadata or modification time, manual
  values, per-tag destination templates, conflict policies.
- The destination of each tag and whether it is ready, already copied or in conflict; the Copy button for the current
  file is disabled while none of its destinations can be copied.
- Write-safe copying (temp file, fsync, SHA-256 read-back, atomic no-clobber rename) with resumable batches.
- Previews for images, text, PDF, audio and video; thumbnail filmstrip with a size-limited cache.
- PDF pages can be browsed with buttons or PageUp/PageDown and zoomed with buttons or Ctrl+Up/Ctrl+Down. They are
  drawn by a bundled, sandboxed PDFium; no system library is needed.
- Audio playback (MP3, FLAC, WAV, OGG) with a position slider.
- *Open with default application* for every file (Ctrl+E), with a message when no application can open it.
- Configurable keyboard shortcuts.
- Validated release tarball for Linux amd64 (see `docs/RELEASE.md`).
- Desktop and Android release together: one tag publishes one GitHub Release with the tarball, the signed APK/AAB and checksums.
