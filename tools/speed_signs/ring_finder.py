"""
Detección de anillos rojos y recorte del interior. Es una copia fiel de
core/.../speedlimit/RingFinder.kt: el modelo se entrena con los mismos recortes que verá
en el celular. Si cambias algo aquí, cámbialo también allá (y al revés).
"""
import numpy as np

SIZE = 32
MIN_RED = 70
MIN_RED_MARGIN = 40
MIN_BOX = 12
MAX_BOX = 220
INSET = 0.12


def red_mask(img):
    r = img[:, :, 0].astype(np.int32)
    g = img[:, :, 1].astype(np.int32)
    b = img[:, :, 2].astype(np.int32)
    return (r >= MIN_RED) & (r - np.maximum(g, b) >= MIN_RED_MARGIN)


def components(mask):
    """Componentes conexas (8 vecinos): lista de (x0, y0, x1, y1, n, sx, sy)."""
    h, w = mask.shape
    labels = np.zeros((h, w), np.int32)
    out = []
    stack = []
    for y in range(h):
        row = mask[y]
        for x in np.nonzero(row)[0]:
            if labels[y, x]:
                continue
            lab = len(out) + 1
            labels[y, x] = lab
            stack.append((x, y))
            x0 = x1 = x
            y0 = y1 = y
            n = 0
            pts = []
            while stack:
                cx, cy = stack.pop()
                n += 1
                pts.append((cx, cy))
                x0 = min(x0, cx); x1 = max(x1, cx); y0 = min(y0, cy); y1 = max(y1, cy)
                for dy in (-1, 0, 1):
                    ny = cy + dy
                    if ny < 0 or ny >= h:
                        continue
                    for dx in (-1, 0, 1):
                        nx = cx + dx
                        if 0 <= nx < w and mask[ny, nx] and not labels[ny, nx]:
                            labels[ny, nx] = lab
                            stack.append((nx, ny))
            out.append((x0, y0, x1 + 1, y1 + 1, n, pts))
    return out


def is_ring(mask, img, comp):
    x0, y0, x1, y1, n, pts = comp
    w, h = x1 - x0, y1 - y0
    if w < MIN_BOX or h < MIN_BOX or w > MAX_BOX or h > MAX_BOX:
        return False
    if not 0.5 <= w / h <= 1.5:
        return False
    fill = n / (w * h)
    if not 0.08 <= fill <= 0.55:
        return False
    # Debe rodear el centro: píxeles en los cuatro lados.
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    p = np.array(pts)
    sides = [(p[:, 0] < cx - w * 0.25).mean(), (p[:, 0] > cx + w * 0.25).mean(),
             (p[:, 1] < cy - h * 0.25).mean(), (p[:, 1] > cy + h * 0.25).mean()]
    if min(sides) < 0.1:
        return False
    # Centro sin rojo (placa blanca con el número).
    ix0, ix1 = int(x0 + w * 0.3), int(x1 - w * 0.3)
    iy0, iy1 = int(y0 + h * 0.3), int(y1 - h * 0.3)
    if ix1 <= ix0 or iy1 <= iy0:
        return False
    inner = mask[iy0:iy1, ix0:ix1]
    if inner.mean() > 0.15:
        return False
    lum = img[iy0:iy1, ix0:ix1].astype(np.float32).mean()
    return lum >= 60


def find_rings(img):
    mask = red_mask(img)
    return [c[:4] for c in components(mask) if is_ring(mask, img, c)]


def crop_interior(img, box):
    """Interior del anillo → 32x32 gris, con contraste normalizado (percentiles 2 y 98)."""
    x0, y0, x1, y1 = [float(v) for v in box]
    w, h = x1 - x0, y1 - y0
    x0 += w * INSET; x1 -= w * INSET; y0 += h * INSET; y1 -= h * INSET
    H, W = img.shape[:2]
    gray = img[:, :, 0] * 0.299 + img[:, :, 1] * 0.587 + img[:, :, 2] * 0.114
    out = np.zeros((SIZE, SIZE), np.float32)
    sw, sh = x1 - x0, y1 - y0
    for j in range(SIZE):
        ya = int(np.floor(y0 + j * sh / SIZE)); yb = max(ya + 1, int(np.floor(y0 + (j + 1) * sh / SIZE)))
        ya = min(max(ya, 0), H - 1); yb = min(max(yb, ya + 1), H)
        for i in range(SIZE):
            xa = int(np.floor(x0 + i * sw / SIZE)); xb = max(xa + 1, int(np.floor(x0 + (i + 1) * sw / SIZE)))
            xa = min(max(xa, 0), W - 1); xb = min(max(xb, xa + 1), W)
            out[j, i] = gray[ya:yb, xa:xb].mean()
    lo, hi = np.percentile(out, 2), np.percentile(out, 98)
    return np.clip((out - lo) / max(hi - lo, 1.0), 0, 1).astype(np.float32)
