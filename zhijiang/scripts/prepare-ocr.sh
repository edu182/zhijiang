#!/usr/bin/env bash
# 从 Apache-2.0 上游拉取 RapidOCR 的 Java 实现与 PP-OCRv4 模型。
# 只在此脚本执行时引入第三方代码；默认工程保持干净。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM="https://github.com/hzkitty/RapidOCR4j-Android.git"
TMP="$ROOT/.ocr-upstream"

echo "拉取 RapidOCR Android 实现（Apache-2.0）..."
rm -rf "$TMP"
git clone --depth 1 "$UPSTREAM" "$TMP"

mkdir -p "$ROOT/ocrlib/src/main/java" "$ROOT/ocrlib/src/main/assets"
cp -R "$TMP/OcrLibrary/src/main/java/." "$ROOT/ocrlib/src/main/java/"
cp "$TMP"/OcrLibrary/src/main/assets/*.onnx "$ROOT/ocrlib/src/main/assets/"
cp "$TMP/LICENSE" "$ROOT/ocrlib/UPSTREAM-LICENSE"

rm -rf "$TMP"
echo "完成。模型文件："
ls -l "$ROOT/ocrlib/src/main/assets"
