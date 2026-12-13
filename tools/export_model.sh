#!/usr/bin/env bash
# Exporta YOLO11n (Ultralytics, AGPL-3.0) a LiteRT/TFLite con entrada 384x640 (16:9 con letterbox).
# Resultado: app/src/main/assets/yolo11n_384x640.tflite
#   Entrada:  float32 [1, 3, 384, 640] (NCHW, RGB, 0..1)
#   Salida:   float32 [1, 84, 5040]: filas 0-3 = cx, cy, w, h normalizados (0..1),
#             filas 4-83 = puntaje por clase COCO (ya con sigmoide).
set -euo pipefail
cd "$(dirname "$0")/.."
WORK="${WORK:-build/model-export}"
mkdir -p "$WORK"
python3 -m venv "$WORK/venv"
"$WORK/venv/bin/pip" install -q "ultralytics==8.4.237" "litert-torch==0.11.1" "ai-edge-litert==2.4.1"
(cd "$WORK" && ./venv/bin/yolo export model=yolo11n.pt format=litert imgsz=384,640)
cp "$WORK/yolo11n.tflite" app/src/main/assets/yolo11n_384x640.tflite
"$WORK/venv/bin/python" tools/verify_model.py app/src/main/assets/yolo11n_384x640.tflite
