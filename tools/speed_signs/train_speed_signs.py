#!/usr/bin/env python3
"""
Entrena el clasificador de señales de velocidad máxima (Perú, R-30) con imágenes sintéticas.

La app encuentra el anillo rojo con visión clásica y recorta su interior; este modelo solo
decide qué número hay adentro (o NONE si no es una señal de velocidad).

  Entrada: float32 [1, 1, 32, 32] (NCHW), gris 0..1, interior del anillo.
  Salida:  float32 [1, N] logits; clases en CLASSES (NONE al final).

Uso:
  build/ml/venv/bin/python tools/speed_signs/train_speed_signs.py \
      --fonts build/ml/fonts --out app/src/main/assets/speed_sign_32.tflite \
      --check build/ml/peru_signs.jpg
"""
import argparse
import glob
import math
import os
import random
import sys
from multiprocessing import Pool

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, os.path.dirname(__file__))
from ring_finder import crop_interior, find_rings  # noqa: E402

CLASSES = ["15", "20", "25", "30", "35", "40", "45", "50", "55", "60", "65", "70", "75", "80", "90", "100", "110", "120", "NONE"]
SPEEDS = CLASSES[:-1]
SIZE = 32
CANVAS = 160
FONTS: list = []


def load_fonts(fonts_dir):
    files = sorted(glob.glob(os.path.join(fonts_dir, "x/*/files/*latin-[678]00-normal.woff")))
    files += [f for f in [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf",
        "/usr/share/fonts/opentype/inter/Inter-Bold.otf",
        "/usr/share/fonts/opentype/inter/InterDisplay-ExtraBold.otf",
    ] if os.path.exists(f)]
    return files


def fit_font(path, text, max_w, max_h):
    size = int(max_h * 1.4)
    while size > 6:
        f = ImageFont.truetype(path, size)
        l, t, r, b = f.getbbox(text)
        if r - l <= max_w and b - t <= max_h:
            return f
        size -= 2
    return ImageFont.truetype(path, 6)


def draw_centered(d, text, font, cx, cy, fill):
    l, t, r, b = font.getbbox(text)
    d.text((cx - (l + r) / 2, cy - (t + b) / 2), text, font=font, fill=fill)


def render_sign(rng, content):
    """Placa blanca con anillo rojo y contenido; devuelve (imagen RGB, máscara del anillo)."""
    bg = tuple(int(v) for v in rng.integers(200, 256, 3)) if rng.random() < 0.7 else tuple(int(v) for v in rng.integers(60, 200, 3))
    img = Image.new("RGB", (CANVAS, CANVAS), bg)
    d = ImageDraw.Draw(img)
    c = CANVAS / 2
    plate_white = tuple(int(v) for v in np.clip(rng.normal(238, 12, 3), 170, 255))
    # Placa rectangular (como en la foto) o solo el disco.
    if rng.random() < 0.7:
        pw = c * rng.uniform(0.9, 1.0)
        d.rectangle([c - pw, c - pw * 1.1, c + pw, c + pw * 1.6], fill=plate_white, outline=(20, 20, 20), width=int(rng.integers(0, 4)))
    R = c * rng.uniform(0.82, 0.92)
    thick = R * rng.uniform(0.11, 0.2)
    red = (int(rng.integers(170, 240)), int(rng.integers(10, 70)), int(rng.integers(20, 75)))
    d.ellipse([c - R, c - R, c + R, c + R], fill=red)
    d.ellipse([c - R + thick, c - R + thick, c + R - thick, c + R - thick], fill=plate_white)
    mask = Image.new("L", (CANVAS, CANVAS), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([c - R, c - R, c + R, c + R], fill=255)
    md.ellipse([c - R + thick, c - R + thick, c + R - thick, c + R - thick], fill=0)

    inner = R - thick
    ink = tuple(int(v) for v in rng.integers(0, 50, 3))
    font = FONTS[int(rng.integers(len(FONTS)))]
    kind, text = content
    if kind == "speed":
        unit = rng.choice(["KPH", "km/h", "Km/h", "KM/H", ""], p=[0.35, 0.3, 0.15, 0.1, 0.1])
        if unit:
            num_h = inner * rng.uniform(0.62, 0.8)
            num_w = inner * (1.55 if len(text) == 3 else 1.3) * rng.uniform(0.85, 1.05)
            f = fit_font(font, text, num_w, num_h)
            draw_centered(d, text, f, c, c - inner * rng.uniform(0.12, 0.25), ink)
            fu = fit_font(font, unit, inner * 0.9, inner * rng.uniform(0.2, 0.28))
            draw_centered(d, unit, fu, c, c + inner * rng.uniform(0.5, 0.62), ink)
        else:
            f = fit_font(font, text, inner * (1.6 if len(text) == 3 else 1.4), inner * rng.uniform(0.75, 0.95))
            draw_centered(d, text, f, c, c, ink)
    elif kind == "text":
        f = fit_font(font, text, inner * 1.4, inner * rng.uniform(0.5, 0.9))
        draw_centered(d, text, f, c, c, ink)
        if rng.random() < 0.5:  # barra diagonal de prohibición
            d.line([c - inner * 0.75, c - inner * 0.75, c + inner * 0.75, c + inner * 0.75], fill=red, width=int(thick * 0.8))
    elif kind == "arrow":
        w = inner * 0.25
        pts = [(c - w, c + inner * 0.6), (c - w, c - inner * 0.1), (c - 2.2 * w, c - inner * 0.1), (c, c - inner * 0.7),
               (c + 2.2 * w, c - inner * 0.1), (c + w, c - inner * 0.1), (c + w, c + inner * 0.6)]
        d.polygon(pts, fill=ink)
        if rng.random() < 0.7:
            d.line([c - inner * 0.75, c - inner * 0.75, c + inner * 0.75, c + inner * 0.75], fill=red, width=int(thick * 0.8))
    elif kind == "shape":
        for _ in range(int(rng.integers(1, 4))):
            x0, y0 = rng.uniform(c - inner * 0.7, c + inner * 0.2, 2)
            d.rectangle([x0, y0, x0 + rng.uniform(5, inner), y0 + rng.uniform(5, inner * 0.6)], fill=ink)
    elif kind == "blank":
        pass
    return img, mask


def degrade(rng, img, mask):
    # Perspectiva aproximada: compresión horizontal (señal vista de costado), giro y corte.
    sx = rng.uniform(0.55, 1.0)
    angle = rng.uniform(-9, 9)
    shear = rng.uniform(-0.12, 0.12)
    c = CANVAS / 2
    a = math.radians(angle)
    cos_a, sin_a = math.cos(a), math.sin(a)
    # Matriz inversa (salida→entrada) para Image.transform AFFINE.
    m = np.array([[cos_a / sx, sin_a + shear, 0], [-sin_a / sx, cos_a, 0]])
    m[0, 2] = c - m[0, 0] * c - m[0, 1] * c
    m[1, 2] = c - m[1, 0] * c - m[1, 1] * c
    coeffs = tuple(m.flatten())
    fill_bg = tuple(int(v) for v in rng.integers(0, 256, 3))
    img = img.transform(img.size, Image.AFFINE, coeffs, resample=Image.BILINEAR, fillcolor=fill_bg)
    mask = mask.transform(mask.size, Image.AFFINE, coeffs, resample=Image.NEAREST, fillcolor=0)

    # Resolución: el anillo puede medir entre ~16 y ~90 px en el cuadro de 1280x720.
    diam = rng.uniform(16, 90)
    scale = diam / (CANVAS * 0.87)
    small = (max(8, int(CANVAS * scale)), max(8, int(CANVAS * scale)))
    if rng.random() < 0.4:
        img = img.filter(ImageFilter.GaussianBlur(rng.uniform(0.3, 1.6)))
    img = img.resize(small, Image.BILINEAR)
    mask = mask.resize(small, Image.NEAREST)
    if rng.random() < 0.3:  # desenfoque por movimiento horizontal
        k = int(rng.integers(2, 4))
        arr = np.asarray(img).astype(np.float32)
        arr = sum(np.roll(arr, i, axis=1) for i in range(k)) / k
        img = Image.fromarray(arr.astype(np.uint8))
    # Luz, contraste, dominante de color y ruido.
    arr = np.asarray(img).astype(np.float32)
    arr = arr * rng.uniform(0.45, 1.25) + rng.uniform(-30, 30)
    arr *= rng.uniform(0.85, 1.15, 3)
    gamma = rng.uniform(0.7, 1.4)
    arr = 255 * np.clip(arr / 255, 0, 1) ** gamma
    arr += rng.normal(0, rng.uniform(0, 9), arr.shape)
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))
    if rng.random() < 0.5:  # compresión JPEG
        import io
        buf = io.BytesIO()
        img.save(buf, "JPEG", quality=int(rng.integers(30, 90)))
        img = Image.open(io.BytesIO(buf.getvalue())).convert("RGB")
    return img, mask


def sample(seed):
    rng = np.random.default_rng(seed)
    if rng.random() < 0.72:
        label = int(rng.integers(len(SPEEDS)))
        content = ("speed", SPEEDS[label])
    else:
        label = len(CLASSES) - 1
        kind = rng.choice(["text", "arrow", "shape", "blank", "partial", "texture"], p=[0.4, 0.15, 0.1, 0.08, 0.17, 0.1])
        if kind == "text":
            content = ("text", str(rng.choice(["E", "P", "5t", "10t", "3.5m", "4.2m", "2.5m", "8t", "X", "STOP", "%d" % rng.integers(1, 10), "130", "150", "5", "8", "12"])))
        elif kind == "partial":
            # Solo un dígito visible (recorte malo): no debe leerse como un límite.
            content = ("text", str(rng.choice(list("0123456789"))))
        elif kind == "texture":
            arr = rng.integers(0, 256, (SIZE, SIZE, 1)).astype(np.float32)
            from scipy.ndimage import gaussian_filter  # noqa
            arr = gaussian_filter(arr[:, :, 0], rng.uniform(0.5, 3))
            arr = (arr - arr.min()) / (np.ptp(arr) + 1e-6)
            return arr.astype(np.float32), label
        else:
            content = (kind, "")
    img, mask = render_sign(rng, content)
    img, mask = degrade(rng, img, mask)
    m = np.asarray(mask) > 0
    ys, xs = np.nonzero(m)
    if len(xs) == 0:
        return np.full((SIZE, SIZE), 0.5, np.float32), len(CLASSES) - 1
    box = [xs.min(), ys.min(), xs.max() + 1, ys.max() + 1]
    # Error típico del detector: la caja se corre unos píxeles.
    jitter = (box[2] - box[0]) * 0.07
    box = [b + rng.uniform(-jitter, jitter) for b in box]
    return crop_interior(np.asarray(img), box), label


def make_dataset(n, seed0, workers):
    with Pool(workers) as p:
        out = p.map(sample, range(seed0, seed0 + n), chunksize=256)
    x = np.stack([o[0] for o in out])[:, None]
    y = np.array([o[1] for o in out], np.int64)
    return x, y


def build_model():
    import torch.nn as nn
    return nn.Sequential(
        nn.Conv2d(1, 24, 3, padding=1), nn.BatchNorm2d(24), nn.ReLU(),
        nn.Conv2d(24, 24, 3, padding=1), nn.BatchNorm2d(24), nn.ReLU(), nn.MaxPool2d(2),   # 16
        nn.Conv2d(24, 48, 3, padding=1), nn.BatchNorm2d(48), nn.ReLU(), nn.MaxPool2d(2),   # 8
        nn.Conv2d(48, 96, 3, padding=1), nn.BatchNorm2d(96), nn.ReLU(), nn.MaxPool2d(2),   # 4
        nn.Flatten(), nn.Dropout(0.3), nn.Linear(96 * 16, 128), nn.ReLU(), nn.Linear(128, len(CLASSES)),
    )


def train(args):
    import torch
    torch.manual_seed(0)
    torch.set_num_threads(os.cpu_count() or 4)
    print(f"Generando {args.n} imágenes sintéticas…", flush=True)
    x, y = make_dataset(args.n, 0, args.workers)
    xv, yv = make_dataset(args.n // 10, 10_000_000, args.workers)
    model = build_model()
    opt = torch.optim.AdamW(model.parameters(), lr=2e-3, weight_decay=1e-4)
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=3e-3, total_steps=args.epochs * math.ceil(len(x) / 256))
    xt, yt = torch.from_numpy(x), torch.from_numpy(y)
    loss_fn = torch.nn.CrossEntropyLoss(label_smoothing=0.05)
    for epoch in range(args.epochs):
        model.train()
        perm = torch.randperm(len(xt))
        total = 0.0
        for i in range(0, len(xt), 256):
            idx = perm[i:i + 256]
            xb = xt[idx]
            # Aumento barato en línea: invertir brillo levemente y desplazar 1 px.
            if random.random() < 0.5:
                xb = torch.roll(xb, shifts=(random.randint(-1, 1), random.randint(-1, 1)), dims=(2, 3))
            opt.zero_grad()
            loss = loss_fn(model(xb), yt[idx])
            loss.backward()
            opt.step()
            sched.step()
            total += loss.item() * len(idx)
        acc = evaluate(model, xv, yv)
        print(f"época {epoch + 1}/{args.epochs}  pérdida {total / len(xt):.3f}  exactitud validación {acc:.3%}", flush=True)
    return model


def evaluate(model, x, y):
    import torch
    model.eval()
    with torch.no_grad():
        pred = model(torch.from_numpy(x)).argmax(1).numpy()
    return float((pred == y).mean())


def check_photo(model, path):
    """Valida con fotos reales: encuentra los anillos y clasifica su interior."""
    import torch
    img = np.asarray(Image.open(path).convert("RGB"))
    rings = find_rings(img)
    print(f"{path}: {len(rings)} anillos rojos encontrados")
    results = []
    model.eval()
    for box in rings:
        crop = crop_interior(img, box)
        with torch.no_grad():
            p = torch.softmax(model(torch.from_numpy(crop[None, None])), 1)[0].numpy()
        k = int(p.argmax())
        results.append((box, CLASSES[k], float(p[k])))
        print(f"  caja {[int(v) for v in box]} → {CLASSES[k]} ({p[k]:.0%})")
    return results


def export(model, out):
    import litert_torch
    import torch
    model.eval()
    edge = litert_torch.convert(model, (torch.zeros(1, 1, SIZE, SIZE),))
    edge.export(out)
    print(f"Modelo exportado: {out} ({os.path.getsize(out) / 1024:.0f} KB)")


def main():
    global FONTS
    ap = argparse.ArgumentParser()
    ap.add_argument("--fonts", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--check", nargs="*", default=[])
    ap.add_argument("--n", type=int, default=120_000)
    ap.add_argument("--epochs", type=int, default=12)
    ap.add_argument("--workers", type=int, default=os.cpu_count() or 4)
    ap.add_argument("--samples", help="guardar una grilla de ejemplos sintéticos en este PNG")
    args = ap.parse_args()
    FONTS = load_fonts(args.fonts)
    print(f"{len(FONTS)} tipografías")
    if args.samples:
        tiles = [sample(s) for s in range(64)]
        grid = Image.new("L", (8 * SIZE, 8 * SIZE))
        for i, (t, lab) in enumerate(tiles):
            grid.paste(Image.fromarray((t * 255).astype(np.uint8)), ((i % 8) * SIZE, (i // 8) * SIZE))
        grid.resize((16 * SIZE, 16 * SIZE), Image.NEAREST).save(args.samples)
        print("etiquetas:", [CLASSES[l] for _, l in tiles])
        return
    model = train(args)
    for c in args.check:
        check_photo(model, c)
    export(model, args.out)


if __name__ == "__main__":
    main()
