"""Verifica el modelo exportado con la imagen de ejemplo de Ultralytics (bus.jpg).

Decodifica la salida igual que la app (letterbox 640x384, cx/cy/w/h normalizados)
y comprueba que detecta el bus y varias personas.
"""
import os
import sys

import numpy as np
from PIL import Image
from ai_edge_litert.interpreter import Interpreter
import ultralytics

model = sys.argv[1]
img = Image.open(os.path.join(os.path.dirname(ultralytics.__file__), "assets", "bus.jpg")).convert("RGB")
W, H = img.size
s = min(640 / W, 384 / H)
nw, nh = round(W * s), round(H * s)
px, py = (640 - nw) // 2, (384 - nh) // 2
canvas = Image.new("RGB", (640, 384), (114, 114, 114))
canvas.paste(img.resize((nw, nh), Image.BILINEAR), (px, py))
x = (np.asarray(canvas, dtype=np.float32) / 255.0).transpose(2, 0, 1)[None]

it = Interpreter(model_path=model)
it.allocate_tensors()
assert list(it.get_input_details()[0]["shape"]) == [1, 3, 384, 640]
it.set_tensor(it.get_input_details()[0]["index"], x)
it.invoke()
out = it.get_tensor(it.get_output_details()[0]["index"])[0]
assert out.shape == (84, 5040), out.shape

scores, classes = out[4:].max(0), out[4:].argmax(0)
found = set(int(c) for c in classes[scores > 0.5])
assert 5 in found and 0 in found, f"Se esperaba bus (5) y persona (0); se obtuvo {found}"
bus = int(np.argmax(np.where(classes == 5, scores, 0)))
cx = (out[0, bus] * 640 - px) / s
print(f"OK: clases {sorted(found)}, bus centrado en x={cx:.0f}px de {W}px")
