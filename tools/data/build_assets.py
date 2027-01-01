#!/usr/bin/env python3
"""
Builds Zenith's sky data (app/src/main/assets/) from public catalogs.

    pip install numpy pillow fonttools
    python tools/data/build_assets.py

Downloads its sources into tools/data/cache/ the first time (about 40 MB), then writes:

  stars.bin           every star to magnitude 9.5 (about 99,000), brightest first
  starinfo.tsv        names, designations, distance and spectral type for those stars, same order
  constellations.json the 88 constellations: names, stick figures, boundaries, label points
  constellation_art/  the constellation drawings, packed into 2048x2048 one-channel pages
  art.json            where each drawing sits on the sky (a small mesh per drawing)
  dso.json            deep-sky objects to magnitude 11, plus every Messier object
  textures/           Milky Way panorama, Moon, Sun and planet maps (WebP)
  textures/hd/        4K maps of the Moon, Jupiter and Saturn and a 2K Neptune, loaded when zoomed in

Sources and licenses (see docs/Credits.md):
  HYG Database v4.1, astronexus      CC BY-SA 4.0       stars
  Stellarium "modern" sky culture    CC BY-SA 4.0       stick figures, names, descriptions
                                     Free Art License   constellation drawings (Johan Meuris)
  d3-celestial, Olaf Frohn           BSD-3-Clause       boundaries, label points, deep-sky objects
  Stellarium textures                see docs/Credits.md (Mellinger Milky Way, LROC Moon, ...)
  CelestiaContent textures           Jupiter, Saturn (CC BY 3.0), Neptune (CC BY 4.0)
"""
import csv
import html
import hashlib
import io
import json
import math
import re
import struct
import sys
import urllib.request
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
CACHE = HERE / "cache"
OUT = HERE.parent.parent / "app" / "src" / "main" / "assets"

# Faintest star kept. Phones show about magnitude 6.5 at full sky; the rest appear as you zoom.
STAR_LIMIT = 9.5
# Faintest deep-sky object kept (Messier objects and named objects are always kept).
DSO_LIMIT = 11.0

# Every source is pinned to a commit, so the script gives the same result whenever it's run. To
# take newer data: change the commit, delete cache/, and run with --update-checksums.
RAW = "https://raw.githubusercontent.com/"
D3 = RAW + "ofrohn/d3-celestial/7e720a3de062059d4c5400a379146a601d9010e0/data/"
STEL = RAW + "Stellarium/stellarium/0f0c6f77f02357d7993ffb3b17f179dee980df6c/"
CELESTIA = RAW + "CelestiaProject/CelestiaContent/b361bb6d993a48a6e3cbe0284c71585d8de9e5f9/textures/"
HYG = RAW + "astronexus/HYG-Database/c7f7f883fe678cc7680169a50ccd7dcc49b060ce/"
FONTS = RAW + "google/fonts/ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9/"
SOURCES = {
    "hyg.csv": HYG + "hyg/CURRENT/hygdata_v41.csv",
    "modern.json": STEL + "skycultures/modern/index.json",
    "modern.md": STEL + "skycultures/modern/description.md",
    "d3-constellations.json": D3 + "constellations.json",
    "d3-borders.json": D3 + "constellations.borders.json",
    "d3-dsos.json": D3 + "dsos.14.json",
    "d3-dsonames.json": D3 + "dsonames.json",
    "d3-messier.json": D3 + "messier.json",
}

# Texture name in the app -> source file, and the size it's scaled to. Plain names are files in
# Stellarium's textures/ folder; "celestia:" ones come from CelestiaContent.
TEXTURES = {
    "milkyway": ("milkyway.png", (2048, 1024)),
    "moon": ("moon_4k.jpg", (2048, 1024)),
    "sun": ("sun.webp", (512, 256)),
    "mercury": ("mercury.png", (512, 256)),
    "venus": ("venus.png", (512, 256)),
    "mars": ("mars.png", (512, 256)),
    "jupiter": ("celestia:hires/jupiter.jpg", (1024, 512)),
    "saturn": ("celestia:hires/saturn.jpg", (1024, 512)),
    "saturn_rings": ("saturn_rings_radial.png", (256, 2)),
    "uranus": ("uranus.png", (512, 256)),
    "neptune": ("celestia:medres/neptune.jpg", (1024, 512)),
    "pluto": ("pluto.png", (512, 256)),
}

GREEK = {
    "Alp": "α", "Bet": "β", "Gam": "γ", "Del": "δ", "Eps": "ε", "Zet": "ζ", "Eta": "η", "The": "θ",
    "Iot": "ι", "Kap": "κ", "Lam": "λ", "Mu": "μ", "Nu": "ν", "Xi": "ξ", "Omi": "ο", "Pi": "π",
    "Rho": "ρ", "Sig": "σ", "Tau": "τ", "Ups": "υ", "Phi": "φ", "Chi": "χ", "Psi": "ψ", "Ome": "ω",
}
SUPERSCRIPT = str.maketrans("0123456789", "⁰¹²³⁴⁵⁶⁷⁸⁹")


# The SHA-256 of every source file, so a changed or damaged download is noticed.
CHECKSUMS = HERE / "sources.sha256"
UPDATE_CHECKSUMS = "--update-checksums" in sys.argv
expected = dict(reversed(line.split()) for line in CHECKSUMS.read_text().splitlines()) if CHECKSUMS.exists() else {}


def fetch(name, url=None):
    """Returns the bytes of a source file, downloading it into the cache the first time."""
    CACHE.mkdir(exist_ok=True)
    path = CACHE / name
    if not path.exists():
        url = url or SOURCES[name]
        print(f"downloading {url}", file=sys.stderr)
        with urllib.request.urlopen(url, timeout=120) as r:
            path.write_bytes(r.read())
    data = path.read_bytes()
    checksum = hashlib.sha256(data).hexdigest()
    if UPDATE_CHECKSUMS:
        expected[name] = checksum
        CHECKSUMS.write_text("".join(f"{expected[n]}  {n}\n" for n in sorted(expected)))
    elif expected.get(name) != checksum:
        sys.exit(f"{name} isn't the file Zenith was built from. Delete {path} and try again, "
                 "or run with --update-checksums if you meant to change it.")
    return data


def unit(ra_deg, dec_deg):
    """Unit vector for a direction given as right ascension and declination in degrees."""
    ra, dec = math.radians(ra_deg), math.radians(dec_deg)
    return (math.cos(dec) * math.cos(ra), math.cos(dec) * math.sin(ra), math.sin(dec))


def r4(x):
    return round(x, 4)


# ---------------------------------------------------------------------------------------------
# Stars

def load_hyg():
    rows = list(csv.DictReader(io.StringIO(fetch("hyg.csv").decode())))
    stars = []
    for r in rows:
        if r["proper"] == "Sol":
            continue
        mag = float(r["mag"])
        if mag > STAR_LIMIT:
            continue
        stars.append(r)
    stars.sort(key=lambda r: float(r["mag"]))
    return stars


def bv_of(r):
    try:
        return float(r["ci"])
    except ValueError:
        # No colour index: guess from the spectral class, else call it sun-like.
        s = (r["spect"] or "G")[0]
        return {"O": -0.3, "B": -0.15, "A": 0.1, "F": 0.4, "G": 0.65, "K": 1.1, "M": 1.5}.get(s, 0.65)


def write_stars(stars, modern, genitive):
    """stars.bin: 'ZST1', count, then per star float32 x, y, z (J2000 unit vector), mag, B-V."""
    common = {}
    for key, names in modern.get("common_names", {}).items():
        if key.startswith("HIP ") and names:
            common[int(key[4:])] = names[0].get("english") or names[0].get("native")
    with open(OUT / "stars.bin", "wb") as f:
        f.write(b"ZST1" + struct.pack("<i", len(stars)))
        for r in stars:
            x, y, z = unit(float(r["ra"]) * 15, float(r["dec"]))
            f.write(struct.pack("<5f", x, y, z, float(r["mag"]), bv_of(r)))
    named = 0
    with open(OUT / "starinfo.tsv", "w", encoding="utf-8") as f:
        f.write("# hip\tname\tdesignation\tconstellation\tdistance_pc\tspectral\n")
        for r in stars:
            hip = int(r["hip"]) if r["hip"] else 0
            name = r["proper"] or (common.get(hip) if float(r["mag"]) < 5 else "") or ""
            named += bool(name)
            con = r["con"]
            gen = genitive.get(con, con)
            desig = ""
            if r["bayer"]:
                b = r["bayer"]
                m = re.match(r"([A-Za-z]+)(?:-?(\d))?", b)
                letter = GREEK.get(m.group(1), m.group(1)) if m else b
                sup = (m.group(2) or "").translate(SUPERSCRIPT) if m else ""
                desig = f"{letter}{sup} {gen}"
            elif r["flam"]:
                desig = f"{r['flam']} {gen}"
            dist = r["dist"] if r["dist"] and float(r["dist"]) < 100000 else ""
            f.write(f"{hip}\t{name}\t{desig}\t{con}\t{dist}\t{r['spect']}\n")
    print(f"stars: {len(stars)} ({named} named)")


# ---------------------------------------------------------------------------------------------
# Constellations

def constellation_texts(md):
    """Description paragraphs from the sky culture's description.md, keyed by English name."""
    # (The line break matters: there's a "### Constellations" before it.)
    part = md.split("\n## Constellations", 1)[1]
    part = re.split(r"\n## ", part, maxsplit=1)[0]
    out = {}
    for block in re.split(r"\n#####\s+", part)[1:]:
        title, _, body = block.partition("\n")
        body = re.sub(r"\s*\[#\d+\]", "", body)            # reference marks
        body = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", body)  # links
        body = html.unescape(body.replace("*", "").replace("_", ""))   # "&lambda;" is a Greek letter
        paras = [" ".join(p.split()) for p in body.strip().split("\n\n") if p.strip()]
        out[title.strip()] = "\n\n".join(paras)
    return out


def build_constellations(hip_pos):
    modern = json.loads(fetch("modern.json"))
    d3 = {f["id"]: f for f in json.loads(fetch("d3-constellations.json"))["features"]}
    borders = json.loads(fetch("d3-borders.json"))["features"]
    texts = constellation_texts(fetch("modern.md").decode())

    out = []
    for c in modern["constellations"]:
        abbr = c["id"].split()[-1]
        d = d3[abbr]["properties"]
        lon, lat = d3[abbr]["geometry"]["coordinates"]
        lines = []
        for chain in c["lines"]:
            pts = [hip_pos[h] for h in chain if h in hip_pos]
            if len(pts) >= 2:
                lines.append([[r4(ra), r4(dec)] for ra, dec in pts])
        english = c.get("common_name", {}).get("english", d["en"])
        if english not in texts:
            raise SystemExit(f"no story for {english}: has modern.md changed?")
        out.append({
            "abbr": abbr,
            "name": d["name"],
            "english": english,
            "genitive": d["gen"],
            "label": [r4(lon % 360), r4(lat)],
            "rank": int(d["rank"]),
            "lines": lines,
            "about": texts[english],
        })
    out.sort(key=lambda c: c["name"])

    edges = []
    for f in borders:
        for seg in f["geometry"]["coordinates"]:
            edges.append([[r4(lon % 360), r4(lat)] for lon, lat in seg])
    data = {
        "note": "Stick figures and descriptions: Stellarium modern sky culture (CC BY-SA 4.0). "
                "Boundaries and label points: d3-celestial (BSD-3-Clause).",
        "constellations": out,
        "boundaries": edges,
    }
    (OUT / "constellations.json").write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")))
    print(f"constellations: {len(out)}, {sum(len(c['lines']) for c in out)} line chains, {len(edges)} boundary edges")
    return modern


# ---------------------------------------------------------------------------------------------
# Constellation drawings

ART_PAGE = 2048
ART_TILE = 408          # 5 x 5 tiles per page, with room for a border
ART_GRID = 9            # each drawing is a 9 x 9 vertex mesh on the sky


def gnomonic(ra, dec, ra0, dec0):
    """Projects (ra, dec) onto the plane touching the sky at (ra0, dec0). Degrees in, plane units out."""
    ra, dec, ra0, dec0 = map(math.radians, (ra, dec, ra0, dec0))
    cosc = math.sin(dec0) * math.sin(dec) + math.cos(dec0) * math.cos(dec) * math.cos(ra - ra0)
    x = math.cos(dec) * math.sin(ra - ra0) / cosc
    y = (math.cos(dec0) * math.sin(dec) - math.sin(dec0) * math.cos(dec) * math.cos(ra - ra0)) / cosc
    return x, y


def gnomonic_inverse(x, y, ra0, dec0):
    """Unit vector for plane point (x, y) on the plane touching the sky at (ra0, dec0) in degrees."""
    ra0, dec0 = math.radians(ra0), math.radians(dec0)
    # Plane basis: e = east, n = north, c = centre.
    c = np.array([math.cos(dec0) * math.cos(ra0), math.cos(dec0) * math.sin(ra0), math.sin(dec0)])
    e = np.array([-math.sin(ra0), math.cos(ra0), 0.0])
    n = np.cross(c, e)
    v = c + x * e + y * n
    return v / np.linalg.norm(v)


def build_art(modern, hip_pos):
    art_dir = OUT / "constellation_art"
    art_dir.mkdir(exist_ok=True)
    for old in art_dir.glob("*"):
        old.unlink()
    pages, meshes = [], []
    for c in modern["constellations"]:
        img = c.get("image")
        if not img:
            continue
        abbr = c["id"].split()[-1]
        anchors = [(a["pos"], hip_pos[a["hip"]]) for a in img["anchors"] if a["hip"] in hip_pos]
        if len(anchors) < 3:
            continue
        w, h = img["size"]
        # Centre of the anchors, as the average of their unit vectors.
        v = np.sum([unit(*p) for _, p in anchors], axis=0)
        v /= np.linalg.norm(v)
        ra0 = math.degrees(math.atan2(v[1], v[0])) % 360
        dec0 = math.degrees(math.asin(v[2]))
        # Affine map from image pixels to the plane, solved from the three anchors.
        src = np.array([[px, py, 1.0] for (px, py), _ in anchors])
        dst = np.array([gnomonic(ra, dec, ra0, dec0) for _, (ra, dec) in anchors])
        m, *_ = np.linalg.lstsq(src, dst, rcond=None)

        raw = fetch("art-" + img["file"].split("/")[-1], STEL + "skycultures/modern/" + img["file"])
        pic = Image.open(io.BytesIO(raw)).convert("L").resize((ART_TILE - 8, ART_TILE - 8), Image.LANCZOS)
        index = len(meshes)
        page, slot = divmod(index, 25)
        while len(pages) <= page:
            pages.append(Image.new("L", (ART_PAGE, ART_PAGE), 0))
        ox, oy = (slot % 5) * ART_TILE + 4, (slot // 5) * ART_TILE + 4
        pages[page].paste(pic, (ox, oy))

        verts = []
        for j in range(ART_GRID):
            for i in range(ART_GRID):
                fu, fv = i / (ART_GRID - 1), j / (ART_GRID - 1)
                px, py = fu * w, fv * h
                x, y = np.array([px, py, 1.0]) @ m
                d = gnomonic_inverse(x, y, ra0, dec0)
                tu = (ox + fu * (ART_TILE - 8)) / ART_PAGE
                tv = (oy + fv * (ART_TILE - 8)) / ART_PAGE
                verts.append([r4(d[0]), r4(d[1]), r4(d[2]), round(tu, 5), round(tv, 5)])
        meshes.append({"abbr": abbr, "page": page, "grid": ART_GRID, "vertices": verts})

    for i, p in enumerate(pages):
        p.save(art_dir / f"page{i}.jpg", "JPEG", quality=85, optimize=True)
    (OUT / "art.json").write_text(json.dumps({
        "note": "Constellation drawings by Johan Meuris, Free Art License, from Stellarium.",
        "pageSize": ART_PAGE, "pages": len(pages), "art": meshes}, separators=(",", ":")))
    print(f"constellation art: {len(meshes)} drawings on {len(pages)} pages")


# ---------------------------------------------------------------------------------------------
# Font

def build_font():
    """Inter with only the characters Zenith can need (Latin, Greek, Cyrillic, symbols) and only the
    weight axis. Android falls back to the phone's own font for anything else."""
    from fontTools import subset
    from fontTools.ttLib import TTFont
    from fontTools.varLib import instancer
    raw = fetch("inter-full.ttf", FONTS + "ofl/inter/Inter%5Bopsz%2Cwght%5D.ttf")
    font = TTFont(io.BytesIO(raw), recalcTimestamp=False)   # so the result is always the same
    keep = [*range(0x20, 0x530), *range(0x1E00, 0x1F00), *range(0x2000, 0x20C0), 0x2122, *range(0x2190, 0x2194),
            0x2212, 0x221A, 0x221E, 0x2248, 0x2260, 0x2264, 0x2265, 0x2609, 0x2715]
    opts = subset.Options()
    opts.layout_features = ["kern", "mark", "mkmk", "ccmp", "locl", "calt"]
    sub = subset.Subsetter(opts)
    sub.populate(unicodes=keep)
    sub.subset(font)
    small = io.BytesIO()
    font.save(small)
    small.seek(0)
    font = instancer.instantiateVariableFont(TTFont(small, recalcTimestamp=False), {"opsz": 14})
    font.recalcTimestamp = False
    font.save(OUT / "fonts" / "Inter.ttf")


# ---------------------------------------------------------------------------------------------
# Deep-sky objects

DSO_TYPES = {
    "gg": "galaxy", "g": "galaxy", "s": "galaxy", "s0": "galaxy", "sd": "galaxy", "i": "galaxy", "e": "galaxy",
    "oc": "open cluster", "gc": "globular cluster", "en": "nebula", "bn": "nebula", "sfr": "nebula",
    "rn": "nebula", "pn": "planetary nebula", "snr": "supernova remnant", "dn": "dark nebula", "pos": "asterism",
}


def build_dsos():
    feats = json.loads(fetch("d3-dsos.json"))["features"]
    names = json.loads(fetch("d3-dsonames.json"))
    messier = {}
    for f in json.loads(fetch("d3-messier.json"))["features"]:
        p = f["properties"]
        messier[p["desig"].replace(" ", "")] = (p["name"], p.get("alt", ""))
    out, seen = [], set()

    def mag_of(p):
        try:
            return float(p["mag"])
        except (TypeError, ValueError):
            return 99.0

    # Messier objects first, from messier.json (it has every one, with common names).
    for f in json.loads(fetch("d3-messier.json"))["features"]:
        p = f["properties"]
        ra, dec = f["geometry"]["coordinates"]
        out.append(dso_entry(p["name"], p["desig"], p.get("alt", ""), p["type"], mag_of(p), p["dim"], ra, dec))
        seen.add(p["desig"].replace(" ", ""))
    for f in feats:
        p = f["properties"]
        desig = p["desig"]
        key = desig.replace(" ", "")
        if key in seen or desig.startswith("M "):
            continue
        name = names.get(desig, {}).get("name", "") or names.get(f.get("id", ""), {}).get("name", "")
        if mag_of(p) > DSO_LIMIT and not name:
            continue
        if p["type"] == "dn" and not name:
            continue  # unnamed dark nebulae have no magnitude to show
        ra, dec = f["geometry"]["coordinates"]
        out.append(dso_entry(desig, "", name, p["type"], mag_of(p), p["dim"], ra, dec))
        seen.add(key)
    (OUT / "dso.json").write_text(json.dumps({
        "note": "From d3-celestial (BSD-3-Clause), compiled from the NGC/IC and Messier catalogs.",
        "objects": out}, ensure_ascii=False, separators=(",", ":")))
    print(f"deep-sky objects: {len(out)}")


# Common names that read better in full (or are spelled oddly in the source).
NAME_FIXES = {
    "Andromeda": "Andromeda Galaxy", "Triangulum": "Triangulum Galaxy", "Whirlpool": "Whirlpool Galaxy",
    "Sombrero": "Sombrero Galaxy", "Bode\u00b4s Galaxy": "Bode's Galaxy", "Praesepe": "Beehive Cluster",
    "Pinwheel": "Pinwheel Galaxy", "Sunflower": "Sunflower Galaxy", "Black Eye": "Black Eye Galaxy",
}


def dso_entry(id_, alt_id, name, kind, mag, dim, ra, dec):
    name = NAME_FIXES.get(name, name).replace("\u00b4", "'")
    size = 0.0
    if dim:
        try:
            size = max(float(x) for x in str(dim).split("x"))  # arcminutes
        except ValueError:
            pass
    return {"id": id_, "alt": alt_id, "name": name, "type": DSO_TYPES.get(kind, "object"),
            "mag": mag if mag < 90 else None, "size": size, "ra": r4(ra % 360), "dec": r4(dec)}


# ---------------------------------------------------------------------------------------------
# Textures

# Large maps loaded only when you zoom in close on a body (textures/hd/).
HD_TEXTURES = {
    "moon": ("moon_4k.jpg", (4096, 2048)),
    "jupiter": ("celestia:hires/jupiter.jpg", (4096, 2048)),
    "saturn": ("celestia:hires/saturn.jpg", (4096, 2048)),
    "neptune": ("celestia:medres/neptune.jpg", (2048, 1024)),
}


def texture_source(file):
    if file.startswith("celestia:"):
        path = file[len("celestia:"):]
        return fetch("celestia-" + path.replace("/", "-"), CELESTIA + path)
    return fetch("tex-" + file, STEL + "textures/" + file)


def build_textures():
    tex = OUT / "textures"
    tex.mkdir(exist_ok=True)
    hd = tex / "hd"
    hd.mkdir(exist_ok=True)
    for old in hd.glob("*"):
        old.unlink()
    for name, (file, size) in HD_TEXTURES.items():
        im = Image.open(io.BytesIO(texture_source(file))).convert("RGB").resize(size, Image.LANCZOS)
        # JPEG: decodes the same everywhere (including the desktop test renderer) and stays small.
        im.save(hd / f"{name}.jpg", quality=88, optimize=True, progressive=False)
    for name, (file, size) in TEXTURES.items():
        raw = texture_source(file)
        im = Image.open(io.BytesIO(raw))
        keep_alpha = name in ("saturn_rings",)
        im = im.convert("RGBA" if keep_alpha else "RGB").resize(size, Image.LANCZOS)
        if name == "saturn_rings":
            im.save(tex / f"{name}.png")
        else:
            im.save(tex / f"{name}.webp", quality=88 if name != "milkyway" else 92, method=6)
    print(f"textures: {len(TEXTURES)}")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    stars = load_hyg()
    hip_pos = {}
    for r in csv.DictReader(io.StringIO(fetch("hyg.csv").decode())):
        if r["hip"]:
            hip_pos[int(r["hip"])] = (float(r["ra"]) * 15, float(r["dec"]))
    genitive = {f["id"]: f["properties"]["gen"] for f in json.loads(fetch("d3-constellations.json"))["features"]}
    modern = build_constellations(hip_pos)
    write_stars(stars, modern, genitive)
    build_art(modern, hip_pos)
    build_dsos()
    build_textures()
    build_font()


if __name__ == "__main__":
    main()
