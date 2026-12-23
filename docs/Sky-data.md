# Sky data

Everything Zenith draws comes from public catalogs, converted into compact files in
`app/src/main/assets/` by `tools/data/build_assets.py`.

```
pip install numpy pillow fonttools
python tools/data/build_assets.py
```

The script downloads its sources the first time (into `tools/data/cache/`, about 65 MB). Each is
pinned to an exact commit, and checked against `tools/data/sources.sha256`, so the result is the
same whenever you run it. It writes:

| File | What it is |
|---|---|
| `stars.bin` | 99,049 stars to magnitude 9.5, brightest first. Header `ZST1`, a count, then five little-endian floats per star: J2000 unit vector x, y, z, magnitude, B−V colour index. |
| `starinfo.tsv` | One line per star in the same order: Hipparcos number, proper name, Bayer/Flamsteed designation, constellation, distance in parsecs, spectral type. Read on a background thread at start-up. |
| `constellations.json` | The 88 constellations: Latin and English names, genitive, label position, rank, stick figures as chains of RA/Dec points, and the description text. Plus the IAU boundaries. |
| `art.json` and `constellation_art/page*.jpg` | 85 constellation drawings packed into four 2048×2048 one-channel (grey) JPEG pages, and for each drawing a 9×9 mesh of sky directions and texture coordinates. The mesh is fitted through three stars per drawing. |
| `dso.json` | 1,526 deep-sky objects: every Messier object, every named object and everything to magnitude 11, with type, magnitude, size and position. |
| `textures/` | The Milky Way panorama (2048×1024), the Moon (2048×1024), Jupiter, Saturn and Neptune (1024×512), and the other maps (512×256), as WebP. Saturn's ring profile as PNG. |
| `textures/hd/` | Large maps loaded only when you zoom in close: the Moon, Jupiter and Saturn at 4096×2048, Neptune at 2048×1024, as JPEG. |
| `fonts/Inter.ttf` | Inter, the typeface for the UI and the sky labels, cut down to the characters Zenith needs (Latin, Greek, Cyrillic and symbols). |

## Changing things

- **Newer sources**: change the commit at the top of the script, delete `tools/data/cache/`, and
  run it with `--update-checksums`. Then look at what changed with `git diff` before keeping it.
- **More or fewer stars**: change `STAR_LIMIT`. Each star costs 20 bytes in the APK and nothing
  per frame unless it's bright enough to show.
- **More deep-sky objects**: change `DSO_LIMIT`.
- **Better names**: `NAME_FIXES` renames deep-sky objects; star names come from HYG's proper
  names, with Stellarium's common names for stars brighter than magnitude 5 that have none.

## Checking the alignment

The Milky Way photograph and the drawings have to line up with the stars. The sky render
test (`./gradlew :sky:test -Psky`) draws scenes such as Orion, Sagittarius and the Moon. Compare
them against a known sky before publishing new data.
