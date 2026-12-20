#!/usr/bin/env bash
# Fetch vendored whisper.cpp v1.9.6 (MIT) into third_party/whisper.cpp
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -f third_party/whisper.cpp/src/whisper.cpp ]; then
  echo "whisper.cpp already present"; exit 0
fi
mkdir -p third_party
curl -L https://github.com/ggml-org/whisper.cpp/archive/refs/tags/v1.9.6.tar.gz -o /tmp/whisper.cpp.tar.gz
tar -xzf /tmp/whisper.cpp.tar.gz -C third_party
mv third_party/whisper.cpp-1.9.6 third_party/whisper.cpp
echo "whisper.cpp v1.9.6 ready in third_party/whisper.cpp"
