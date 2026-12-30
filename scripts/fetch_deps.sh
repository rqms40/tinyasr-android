#!/usr/bin/env bash
set -euo pipefail

# 1. Sparse-clone dkaraush/tinyasr (Rust runtime + C headers) and compile Android static libs
if [ ! -d "native/tinyasr" ]; then
  git clone --depth 1 --filter=blob:none --sparse https://github.com/dkaraush/tinyasr.git native/tinyasr
  (cd native/tinyasr && git sparse-checkout set src include)
fi

rustup target add aarch64-linux-android x86_64-linux-android

(
  cd native/tinyasr
  cargo build --release --features c-api --target aarch64-linux-android
  cargo build --release --features c-api --target x86_64-linux-android
)

mkdir -p app/src/main/cpp/prebuilt/arm64-v8a app/src/main/cpp/prebuilt/x86_64 app/src/main/cpp/include
cp native/tinyasr/target/aarch64-linux-android/release/libtinyasr.a app/src/main/cpp/prebuilt/arm64-v8a/
cp native/tinyasr/target/x86_64-linux-android/release/libtinyasr.a app/src/main/cpp/prebuilt/x86_64/
cp native/tinyasr/include/tinyasr.h native/tinyasr/include/tinylid.h app/src/main/cpp/include/

# 2. Download core bundled offline models from Hugging Face (TelegramMessenger/TinyASR)
mkdir -p app/src/main/assets/models
BASE_URL="https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models"
for f in silero_vad.onnx.gz tinylid.bin.gz tinypar.tpar.gz en-ru-uk.tzf.gz; do
  if [ ! -f "app/src/main/assets/models/$f" ]; then
    echo "Downloading $f..."
    curl -fsSL "$BASE_URL/$f" -o "app/src/main/assets/models/$f"
  fi
done

echo "Done! Build with: ./gradlew assembleRelease"
