# TinyASR — Offline Voice Notes & Speech-to-Text for Android

Native Android Jetpack Compose (Material 3 / Material You) **Offline Voice Notes & Voice-Message Transcriber** powered by **[TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR)** — Telegram's lightweight, zero-dependency, on-device INT4 Zipformer speech recognition engine.

## Install

Download the latest APK directly from **[Releases](https://github.com/rqms40/tinyasr-android/releases)** and install on any Android 8.0+ device (`arm64-v8a` & `x86_64`).

Works **100% offline immediately after install** with bundled English/Russian/Ukrainian (`en-ru-uk`), Silero VAD, TinyLID (78 languages), and TinyPAR paragraph segmentation.

## Use Cases & Features

- **Offline Voice Notes Recorder (`Record`)**: Like Pixel Recorder on any Android phone across 75 languages — live streaming transcription, full-context second-pass refinement on stop (`beam=4` or `beam=1`), automatic punctuation, End-of-Turn (EOU) telemetry, TinyPAR auto-paragraphs, and automatic saving into your library.
- **Searchable Notes Library with Tap-to-Seek Audio Sync (`Notes`)**: Full-text offline search across every recording and imported voice note, built-in audio player with real-time synchronized word highlighting, tap any word to jump playback to that exact timestamp, rename notes, and export plain text, Markdown, or `.srt` subtitles.
- **Share Voice Messages from Telegram / WhatsApp (`ACTION_SEND`)**: Share any audio file or voice message from another app directly to **TinyASR** to decode and transcribe it offline (with automatic language detection via TinyLID) and save it to Notes.
- **Audio File Benchmark & TinyLID Lab (`Import`)**: Transcribe `.wav`, `.mp3`, `.m4a`, `.ogg`, `.opus`, `.flac` locally via `MediaCodec` with `× realtime` speedup metrics, or test the 78-language TinyLID spoken language detector paired with Silero VAD.
- **Offline Model Manager (`Models`)**: Browse, search, download, and switch across all 38 quantized INT4 packs (75 languages + dialects) straight from Hugging Face.

## Building from Source

Requires JDK 17+, Android SDK/NDK 27, and Rust (`rustup` + `cargo`).

```bash
chmod +x scripts/fetch_deps.sh
./scripts/fetch_deps.sh
./gradlew assembleRelease
```

## License

Apache-2.0 (matching [TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) and [dkaraush/tinyasr](https://github.com/dkaraush/tinyasr)).
