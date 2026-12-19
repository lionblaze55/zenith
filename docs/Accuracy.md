# Accuracy

Everything is calculated on the phone, with no internet connection, from published formulas.

## Stars and deep-sky objects

Star positions come from the HYG database (Hipparcos for the brighter stars), for the year 2000.
Zenith turns them into today's positions by applying precession and nutation (Meeus, chapters
21 and 22). Proper motion, the stars' own slow drift, isn't applied. That matters only over
thousands of years and for a handful of nearby stars.

## Sun, Moon and planets

| Body | Method | Typical error, 1800–2050 |
|---|---|---|
| Sun | Meeus ch. 25 | 8″ |
| Moon | Meeus ch. 47 (ELP-2000/82, 120 terms), from your exact location | 4″ |
| Mercury, Venus | JPL Keplerian elements (Standish), with light-time | under 25″ |
| Mars | same | about 1′ |
| Jupiter, Saturn | same | up to 3′ and 7′ |
| Uranus, Neptune, Pluto | same | 1–2′ |

These are the worst differences from PyEphem (which uses the full VSOP87 and ELP theories)
across three places and five dates from 1995 to 2040. The unit tests check them
(`sky/src/test/.../AstroTest.kt`). For scale, the Moon is 30′ wide and the sharpest eyes resolve
about 1′.

Rising and setting times match PyEphem to within 2 minutes (a few minutes in the Arctic, where
things rise at a shallow angle), and twilight times and Moon phases to within 5 minutes.

The Moon's position takes account of where you stand on the Earth. From the side of the Earth
facing the Moon, it can be up to a degree from where it appears from the Earth's centre.

Outside 1800–2050 the planet elements slowly lose accuracy: by the year 1000 or 3000 expect
errors of a degree or more for the outer planets. The time scale (ΔT) uses the NASA eclipse
polynomials, which grow uncertain over thousands of years.

## The atmosphere

Refraction lifts objects near the horizon by about half a degree (Sæmundsson's formula, for
10 °C at sea level). It's on by default and can be turned off in Layers. Rising and setting times
always include it, as almanacs do.

Near the horizon stars are dimmed by about 0.2 magnitudes per airmass, so they fade as they
set, as they do outside.

## Magnitudes

Planet brightness uses the formulas in Meeus ch. 41, including Saturn's rings. They agree with
PyEphem to about 0.3 magnitudes.
