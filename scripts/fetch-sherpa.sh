#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/libs
file=app/libs/sherpa-onnx-static-link-onnxruntime-1.12.40.aar
expected=f6c225258b8528ab7537ff92fbb452df4c68d31632c19f45c8ddb9b56eea238d
if [[ -f "$file" ]] && echo "$expected  $file" | sha256sum -c -; then exit 0; fi
trap 'rm -f "$file.tmp"' EXIT
curl --fail --location --retry 3 https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.40/sherpa-onnx-static-link-onnxruntime-1.12.40.aar -o "$file.tmp"
echo "$expected  $file.tmp" | sha256sum -c -
mv "$file.tmp" "$file"
