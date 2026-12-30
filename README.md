# TinyASR Android Lab

Native Android Jetpack Compose (Material 3 / Material You) test app for **[TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR)** — Telegram's lightweight, zero-dependency, on-device INT4 Zipformer speech recognition engine.

## Install

Download the latest APK directly from **[Releases](https://github.com/rqms40/tinyasr-android/releases)** and install it on your Android device (Android 8.0+ / `arm64-v8a` & `x86_64`).

Works **100% offline immediately after install** with bundled English/Russian/Ukrainian (`en-ru-uk`), Silero VAD, TinyLID (78 languages), and TinyPAR paragraph segmentation.

## Features

- **Live Streaming + Second Pass**: Real-time microphone transcription with live waveform, streaming partials, full-context pause/finish re-decoding (`beam=4` or `beam=1`), automatic punctuation, End-of-Turn (EOU) probability telemetry, and optional word-level timestamp chips.
- **Offline File Transcription & Benchmark**: Decodes `.wav`, `.mp3`, `.m4a`, `.ogg`, `.flac` locally via Android `MediaCodec` to 16 kHz mono, runs TinyASR's bounded-RAM full-context decoder, reports `× realtime` speedup, and exports plain text or `.srt` subtitles.
- **TinyLID Lab (78 Languages)**: Spoken language identification using the 4-bit Whisper-tiny encoder + Silero VAD speech extraction (`tinylid_speech`), supporting Fast vs Exact 30s modes and Installed-Only restriction.
- **Offline Model Manager (38 Packs / 75 Languages)**: Browse, search, download, and manage any of the 38 quantized INT4 packs directly from Hugging Face.
- **Engine Controls & Context Biasing**: Big-core CPU pinning, configurable thread count, TinyPAR auto-paragraphs, low-CPU streaming mode, and BPE context biasing (`title`, `description`, `caption`, `score`).

## Building from Source

Requires JDK 17+, Android SDK/NDK 27, and Rust (`rustup` + `cargo`).

```bash
chmod +x scripts/fetch_deps.sh
./scripts/fetch_deps.sh
./gradlew assembleRelease
```

## License

Apache-2.0 (matching [TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) and [dkaraush/tinyasr](https://github.com/dkaraush/tinyasr)).
