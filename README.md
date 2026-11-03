# Cassette (كاسيت)

Retro cassette/VHS media player for Android phones and tablets — by Mohammed Hussein (iegy.net).

- Source: this private repo (`iegy/ca`). Public downloads: `iegy/mp` releases.
- Engines: Media3 ExoPlayer + FFmpeg decoders, and libVLC (auto-selected per file, automatic fallback).
- Release: bump `versionCode`/`versionName` in `app/build.gradle.kts`, add notes to `CHANGELOG.md`, push to main (or run the workflow manually).
  CI builds signed per-ABI APKs and, if the `MP_TOKEN` secret exists, publishes them to `iegy/mp`.

Secrets used by CI: `CASSETTE_KEYSTORE_B64`, `CASSETTE_STORE_PASSWORD`, `CASSETTE_KEY_ALIAS`, `CASSETTE_KEY_PASSWORD`, optional `MP_TOKEN`.
