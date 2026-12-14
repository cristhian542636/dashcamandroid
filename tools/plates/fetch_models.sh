#!/usr/bin/env bash
# Descarga los modelos de patentes que van en app/src/main/assets (ambos MIT).
#  - Detector: open-image-models (ankandrew), YOLOv9-t 640, con NMS dentro del grafo.
#  - OCR: fast-plate-ocr (ankandrew), CCT-XS v2 "global": 10 posiciones x 37 caracteres.
# El OCR no lista Perú entre sus regiones, pero su alfabeto (0-9, A-Z) cubre las placas
# peruanas; el formato (ABC-123, A1B-234, motos 1234-5A) lo valida core/plates/PeruPlate.kt.
set -euo pipefail
out="${1:-app/src/main/assets}"
curl -fL -o "$out/plate_detector_640.onnx" \
  https://github.com/ankandrew/open-image-models/releases/download/assets/yolo-v9-t-640-license-plates-end2end.onnx
curl -fL -o "$out/plate_ocr_cct_xs.onnx" \
  https://github.com/ankandrew/cnn-ocr-lp/releases/download/arg-plates/cct_xs_v2_global.onnx
sha256sum "$out/plate_detector_640.onnx" "$out/plate_ocr_cct_xs.onnx"
