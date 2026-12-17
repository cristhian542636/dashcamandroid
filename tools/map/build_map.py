#!/usr/bin/env python3
"""
Arma el mapa de calles que va dentro de la app (sin Internet): app/src/main/assets/map/peru_lima.bin

Fuente: Overture Maps (tema transportation, datos de OpenStreetMap, licencia ODbL), leído
directo de su bucket público en S3, sin cuenta:
  - Lima Metropolitana y Callao: todas las pistas para autos, con su nombre.
  - Resto del Perú: autopistas, troncales y vías principales (Panamericana, Central, etc.).

Uso (en un entorno con pyarrow y shapely):
  python3 -m venv .venv && .venv/bin/pip install pyarrow shapely
  .venv/bin/python tools/map/build_map.py [release] [salida]

Formato (big-endian, enteros "varint" sin signo y "zigzag" para los que tienen signo):
  "DCMAP" + versión (1 byte) + texto de la fuente (UTF de Java)
  varint N nombres; cada uno: varint largo + UTF-8
  varint N vías; cada una: clase (1 byte), varint nombre+1 (0 = sin nombre), varint N puntos,
  y los puntos como diferencias zigzag de (lat, lon) en 1e-5 grados (~1 m), el primero
  respecto de (0, 0).
Las clases están en core/map/RoadMap.kt (RoadClass).
"""
import collections
import io
import struct
import sys

import pyarrow.compute as pc
import pyarrow.dataset as ds
import pyarrow.fs as fs
import shapely
from shapely.geometry import LineString, MultiLineString
from shapely.prepared import prep

RELEASE = sys.argv[1] if len(sys.argv) > 1 else "2026-12-16.0"
OUT = sys.argv[2] if len(sys.argv) > 2 else "app/src/main/assets/map/peru_lima.bin"
BUCKET = f"overturemaps-us-west-2/release/{RELEASE}"

# Lima Metropolitana + Callao (Ancón a Pucusana, mar a Chosica).
LIMA = (-77.25, -12.55, -76.62, -11.70)
# Perú completo (el contorno exacto se aplica después con el límite del país).
PERU = (-81.41, -18.36, -68.65, 0.04)

# Clase de Overture -> clase de la app (0 = más importante).
LIMA_CLASSES = {
    "motorway": 0, "trunk": 1, "primary": 2, "secondary": 3, "tertiary": 4,
    "residential": 5, "unclassified": 5, "living_street": 5,
}
PERU_CLASSES = {"motorway": 0, "trunk": 1, "primary": 2}

ABBREV = [
    ("Avenida ", "Av. "), ("Jirón ", "Jr. "), ("Jiron ", "Jr. "), ("Calle ", "Ca. "),
    ("Pasaje ", "Psje. "), ("Prolongación ", "Prol. "), ("Carretera ", "Carr. "),
]

s3 = fs.S3FileSystem(anonymous=True, region="us-west-2")


def bbox_filter(b):
    return ((pc.field(("bbox", "xmin")) > b[0]) & (pc.field(("bbox", "xmax")) < b[2]) &
            (pc.field(("bbox", "ymin")) > b[1]) & (pc.field(("bbox", "ymax")) < b[3]))


def roads(b, classes):
    d = ds.dataset(f"{BUCKET}/theme=transportation/type=segment/", filesystem=s3, format="parquet")
    f = (pc.field("subtype") == "road") & pc.field("class").isin(list(classes)) & bbox_filter(b)
    t = d.to_table(columns=["class", "geometry", "names"], filter=f)
    names = [spanish(n) for n in t.column("names").to_pylist()]
    geoms = shapely.from_wkb(t.column("geometry").to_pylist())
    return list(zip(t.column("class").to_pylist(), geoms, names))


def spanish(names):
    """Nombre en español si Overture lo tiene; si no, el principal."""
    if not names:
        return None
    common = names.get("common") or []
    common = dict(common) if isinstance(common, list) else common
    name = common.get("es") or names.get("primary")
    # Algunos tramos solo traen el nombre traducido al inglés ("East Javier Prado Avenue"):
    # mejor sin nombre, el tramo vecino trae el correcto.
    if name and name.endswith((" Avenue", " Street", " Road", " Highway", " Expressway")):
        return None
    return name


def peru_boundary():
    d = ds.dataset(f"{BUCKET}/theme=divisions/type=division_area/", filesystem=s3, format="parquet")
    f = (pc.field("country") == "PE") & (pc.field("subtype") == "country") & bbox_filter(
        (PERU[0] - 1, PERU[1] - 1, PERU[2] + 1, PERU[3] + 1))
    t = d.to_table(columns=["geometry"], filter=f)
    return shapely.union_all(shapely.from_wkb(t.column("geometry").to_pylist()))


def short(name):
    if not name:
        return None
    for a, b in ABBREV:
        if name.startswith(a):
            return b + name[len(a):]
    return name


def merged(rows, classes, tolerance):
    """Une los tramos seguidos de la misma vía (misma clase y nombre) y simplifica."""
    groups = collections.defaultdict(list)
    for cls, g, name in rows:
        if g is None or g.geom_type != "LineString":
            continue
        groups[(classes[cls], short(name))].append(g)
    out = []
    for (cls, name), lines in groups.items():
        m = shapely.line_merge(MultiLineString(lines))
        parts = m.geoms if hasattr(m, "geoms") else [m]
        for p in parts:
            p = p.simplify(tolerance, preserve_topology=False)
            if p.length > 0:
                out.append((cls, name, p))
    return out


def varint(buf, v):
    while True:
        b = v & 0x7F
        v >>= 7
        if v:
            buf.write(bytes([b | 0x80]))
        else:
            buf.write(bytes([b]))
            return


def zigzag(v):
    return (v << 1) ^ (v >> 63)


def main():
    lima_rows = roads(LIMA, LIMA_CLASSES)
    print("Lima: tramos", len(lima_rows))
    lima = merged(lima_rows, LIMA_CLASSES, 0.00002)

    peru_rows = roads(PERU, PERU_CLASSES)
    border = prep(peru_boundary())
    lima_box = shapely.box(*LIMA)
    peru_rows = [r for r in peru_rows if r[1] is not None and border.intersects(r[1])
                 and not lima_box.contains(r[1])]
    print("Perú: tramos", len(peru_rows))
    peru = merged(peru_rows, PERU_CLASSES, 0.0001)

    ways = sorted(lima + peru, key=lambda w: -w[0])  # las menores primero
    names = sorted({n for _, n, _ in ways if n})
    index = {n: i for i, n in enumerate(names)}

    buf = io.BytesIO()
    buf.write(b"DCMAP" + bytes([1]))
    src = f"© OpenStreetMap · Overture {RELEASE}".encode("utf-8")
    buf.write(struct.pack(">H", len(src)) + src)
    varint(buf, len(names))
    for n in names:
        b = n.encode("utf-8")
        varint(buf, len(b))
        buf.write(b)
    varint(buf, len(ways))
    points = 0
    for cls, name, line in ways:
        coords = [(round(y * 1e5), round(x * 1e5)) for x, y in line.coords]
        dedup = [coords[0]] + [c for a, c in zip(coords, coords[1:]) if c != a]
        if len(dedup) < 2:
            dedup = coords[:2]
        buf.write(bytes([cls]))
        varint(buf, index[name] + 1 if name else 0)
        varint(buf, len(dedup))
        plat, plon = 0, 0
        for lat, lon in dedup:
            varint(buf, zigzag(lat - plat))
            varint(buf, zigzag(lon - plon))
            plat, plon = lat, lon
        points += len(dedup)
    data = buf.getvalue()
    with open(OUT, "wb") as f:
        f.write(data)
    by_cls = collections.Counter(c for c, _, _ in ways)
    print(f"{OUT}: {len(data) / 1e6:.2f} MB, {len(ways)} vías, {points} puntos, {len(names)} nombres")
    print("por clase:", dict(sorted(by_cls.items())))


if __name__ == "__main__":
    main()
