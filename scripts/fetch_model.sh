#!/bin/sh
# Downloads the age model (Apache-2.0, 4-bit ONNX, ~57 MB) and checks its sha256.
set -e
cd "$(dirname "$0")/.."
URL=https://huggingface.co/onnx-community/fairface_age_image_detection-ONNX/resolve/main/onnx/model_q4.onnx
OUT=app/src/main/assets/age_fairface_q4.onnx
curl -L --fail -o "$OUT" "$URL"
echo "f40cbbf9053eeb493b16b7a0113e6e5eccedc2e155fa75b6456fb4c4bfd0f321  $OUT" | sha256sum -c -
