# Sky data

Everything Zenith draws comes from public catalogs, converted into compact files in
`app/src/main/assets/` by `tools/data/build_assets.py`.

The script downloads its sources the first time (into `tools/data/cache/`, about 65 MB). Each is
pinned to an exact commit, and checked against `tools/data/sources.sha256`, so the result is the
same whenever you run it.

## The files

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

The files are in the repository, so you only need the script to change what's in them. There are two
ways:

**By hand**, for something small. `starinfo.tsv`, `constellations.json` and `dso.json` are text, and you
can edit them directly. Make the same change in the script if you want it to last, because running
the script writes the files anew.

**With the script**, for anything that follows a rule. It needs Python and a few packages:

```
pip install numpy pillow fonttools
python tools/data/build_assets.py
```

| To change | Where |
|---|---|
| the name of a galaxy, cluster or nebula | add it to `NAME_FIXES`: the catalog's name, then yours |
| the name of a star | the second column of `starinfo.tsv`. Keep the tabs, and one line per star. |
| a constellation's story | `about` in `constellations.json` |
| how many stars there are | `STAR_LIMIT`, the faintest magnitude. Each star adds 20 bytes to the app and costs nothing while it's too faint to show. |
| how many deep-sky objects | `DSO_LIMIT` |
| a planet's map | `TEXTURES` and `HD_TEXTURES`: the source and the size |
| the letters in the font | `build_font`. The font is cut down to the letters Zenith uses, so a name in a new alphabet needs them added here, or it shows as empty boxes. |

**To take newer versions of the sources**, change the commit in their address at the top of the script,
delete `tools/data/cache/`, and run it with `--update-checksums`. Then look at what changed with
`git diff` before keeping it.

After any change, run `./gradlew :sky:test`. It checks that the files load and that well-known objects
can still be found.

## The script, step by step

`main` at the bottom of `build_assets.py` calls these in order. Each writes its files and can be read by
itself.

| Function | What it does |
|---|---|
| `fetch` | downloads a source once and checks it against `sources.sha256` |
| `load_hyg` | reads the star catalog |
| `write_stars` | writes `stars.bin` and `starinfo.tsv` |
| `build_constellations` | puts together names, figures, borders and stories |
| `build_art` | lays each drawing over three of its stars and packs the pictures |
| `build_dsos` | picks the deep-sky objects and names them |
| `build_textures` | scales the maps |
| `build_font` | cuts Inter down to the letters needed |

`SkyCatalog.kt` reads the results. If you change a file's format, change both, and the table above.

## Checking the alignment

The Milky Way photograph and the drawings have to line up with the stars. The sky renders
(`./gradlew :sky:test -Psky`) include Orion, Sagittarius and the Moon. Compare them with a sky you know
before publishing new data.
