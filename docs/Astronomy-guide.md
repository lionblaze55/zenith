# Astronomy

The ideas behind `astro/`: what the numbers mean, how a position is worked out, and how to check one.
You don't need this to change how Zenith looks, only to change where things are.

## Directions

Everything on the sky is so far away that only its direction matters. A direction is stored as a
`Vec3` of length 1: how far to go along x, y and z.

What x, y and z point at depends on the **frame**. The same star has different numbers in each, and
nearly every mistake in this kind of code is mixing two of them up.

| Frame | x points to | z points to | Used for |
|---|---|---|---|
| J2000 | the March equinox of the year 2000 | the north celestial pole of 2000 | everything that's stored |
| True of date | the same, now | the pole, now | inside `Frames.kt` only |
| Ecliptic | the March equinox | at right angles to the Earth's orbit | the formulas for the Sun, Moon and planets |
| Horizon | east (and y north) | straight up | where something appears for you |

The Earth's axis wobbles slowly (**precession**, one turn in 26,000 years) with a small nod on top
(**nutation**). That's why "the pole now" and "the pole in 2000" differ, by about a third of a degree
so far.

Two ways of giving a direction in words:

- **Right ascension and declination** are longitude and latitude on the sky, in the J2000 frame.
  Right ascension runs 0 to 360°, or 0 to 24 hours; an hour is 15°.
- **Azimuth and altitude** are for the horizon frame: degrees from north through east, and degrees up.

In code:

```
val vega = Vec3.fromRaDecDeg(279.23, 38.78)                       // J2000
val h = Frames.worldMatrix(jd, lat, lon) * vega                   // where it is for you
val azimuth = Frames.azimuth(h)
val altitude = Frames.altitude(h)
```

`Frames.worldMatrix` goes straight from J2000 to horizon, precession and nutation included. It's the
one you nearly always want. It gives where a star is; `Frames.refract` gives where it *appears*, which
near the horizon is up to half a degree higher because the air bends the light.

Latitude is positive north, longitude positive **east**, so New York is 40.7, −74.0.

## Time

The app counts in Unix milliseconds. The formulas want days, on two different clocks:

| Name | What it is | How to get it |
|---|---|---|
| Julian day (UT) | days since 4713 BC, by the Earth's rotation | `Time.jdUt(epochMs)` |
| Julian day (TT) | the same by atomic clocks, about 69 seconds ahead | `Time.jdTt(jdUt)` |
| `t` | centuries of TT since the year 2000 | `Time.centuries(jdTt)` |

Which way the Earth faces depends on UT. Where the planets are depends on TT. The difference is ΔT. It
hardly matters today, but over centuries it grows to hours.

**Sidereal time** is which way the Earth is turned against the stars, as an angle. It gains four
minutes a day on the clock, which is why the constellations change with the seasons.
`Time.last(jdUt, lon)` gives it for your longitude.

A Julian day starts at noon, so midnight ends in .5.

## Where a planet is

`Ephemeris.of(body, jdUt, observer)` gives a `BodyState` with everything about one body: direction,
distance, brightness, size, phase. `Ephemeris.all` does them all at once. Inside, for a planet:

1. `Planets.kt` works out where the planet and the Earth are on their orbits, and the direction from
   one to the other. It does that twice more, for the time the light left the planet.
2. `Ephemeris.kt` moves that from the centre of the Earth to where you are.
3. From the triangle Sun, planet, you: the phase, and with the distances, the brightness.

The Moon has 120 small corrections of its own in `Moon.kt`, because the Sun pulls it about. Moving
from the Earth's centre to you matters most for the Moon, up to a degree.

Bodies are given in the J2000 frame like the stars, so the renderer can treat them alike.

## Rising and setting

`Events.riseSet` doesn't solve an equation. It walks through 24 hours in steps of 10 minutes,
watching the altitude, and when it passes zero it halves the step until it has the moment to a second.
That works for anything that has a direction: pass it a function that gives one.

```
val times = Events.riseSet(jd, observer) { vega }
```

"Zero" is a little below the horizon, −0.57°, because of refraction. For the Sun and Moon it's lower
still, because they count as up when their top edge shows.

`Events.twilight` does the same with the Sun at −6°, −12° and −18°.

## Units

| Thing | Unit |
|---|---|
| Angles in the maths | radians |
| Angles in names ending in `Deg`, in `BodyState`, in `alt`/`az`/`lat`/`lon`/`fov` | degrees |
| Distances of planets | AU (Earth to Sun, 149.6 million km) |
| Distances of stars | parsecs (3.26 light years) |
| Sizes of deep-sky objects | arcminutes (a 60th of a degree) |
| Brightness | magnitudes: smaller is brighter, and 5 magnitudes are a factor of 100 |

`DEG` and `RAD` convert: `sin(30 * DEG)`, `asin(0.5) * RAD`.

## Where the formulas come from

Most are from *Astronomical Algorithms* by Jean Meeus, second edition. If you plan to work on this
part, buy it. The names in the code follow it closely enough to read them side by side.

| Code | Source |
|---|---|
| `Time.deltaT` | Espenak and Meeus, [NASA's eclipse pages](https://eclipse.gsfc.nasa.gov/SEhelp/deltatpoly2004.html) |
| `Time.gmst`, `Time.gast` | Meeus, chapter 12 |
| `Frames.dateToHorizon` | Meeus, chapter 13 |
| `Frames.refraction` | Meeus, chapter 16 |
| `Frames.precession` | Meeus, chapter 21 |
| `Frames.nutation`, `Frames.meanObliquity` | Meeus, chapter 22 |
| `Ephemeris.sunEcliptic` | Meeus, chapter 25 |
| the observer's place on the Earth | Meeus, chapter 11 |
| `Moon.ecliptic` | Meeus, chapter 47 |
| `Planets.kt` | [JPL's approximate positions](https://ssd.jpl.nasa.gov/planets/approx_pos.html), table 1 |
| magnitudes | Meeus, chapter 41 |
| `StarPhysics.temperatureFromBv` | Ballesteros 2012 |
| `StarPhysics.bolometricCorrection` | Flower 1996, corrected by Torres 2010 |

## Checking a position

- **Against another program.** [Stellarium](https://stellarium.org) is the easiest: set the same place
  and time, click the object and compare. For the planets,
  [JPL Horizons](https://ssd.jpl.nasa.gov/horizons/) is the last word.
- **With the tests.** `AstroTest.kt` compares every body with PyEphem, for three places and five
  dates. To add dates or places, edit `tools/test/make_fixtures.py` and run it (`pip install ephem`
  first).

To print something while you're working, add a test. Tests in `sky/` run in seconds, without a phone:

```
@Test fun marsTonight() {
    val london = Observer(51.5, -0.13)
    val jd = Time.jdUt(Instant.parse("2027-02-19T22:00:00Z").toEpochMilli())
    val mars = Ephemeris.of(Body.MARS, jd, london)
    val h = Frames.worldMatrix(jd, london.lat, london.lon) * mars.dir
    println("Mars: ${Frames.altitude(h)} up, azimuth ${Frames.azimuth(h)}, magnitude ${mars.magnitude}")
}
```

```
./gradlew :sky:test --tests "*marsTonight*"
```

## Common mistakes

| What you see | What it probably is |
|---|---|
| Off by a third of a degree or so | J2000 used where the frame of date was meant, or the other way round |
| Off by half a degree, only near the horizon | refraction added twice, or not at all |
| The Moon is off by up to a degree | seen from the Earth's centre, not from the observer |
| Off by 15° for every hour from Greenwich | the sign of the longitude, or local time where UT was meant |
| East and west swapped | azimuth counted from north through west, or `atan2` with its arguments swapped |
| Wild numbers | degrees where radians were wanted |
| A jump at midnight or at 0° | an angle that needs `norm360` or `norm180` |

## Making it more accurate

[Accuracy](Accuracy.md) has the numbers now. The first things to improve would be:

- **Jupiter and Saturn**, up to 3 and 7 arcminutes off. The VSOP87 theory gets them to an arcsecond.
  It's a long table of numbers, and would replace `Planets.geocentric` and nothing else.
- **Stars that move.** Proper motion isn't applied. The HYG catalog has it, so it would be two more
  columns in `stars.bin` and a step in `Stars.dir`.

`AstroTest` prints the largest differences, so you can see whether a change helped.
