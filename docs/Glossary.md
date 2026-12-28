# Glossary

Words you'll meet in the code and in these pages.

## The sky

**Altitude**: how high something is, in degrees. 0 is the horizon, 90 straight up.

**Aberration**: a shift of up to 20″ in where things appear, because the Earth is moving.

**Azimuth**: compass direction in degrees, from north (0) through east (90).

**Arcminute (′), arcsecond (″)**: a 60th and a 3,600th of a degree. The Moon is 30′ wide.

**AU**: astronomical unit, the distance from the Earth to the Sun.

**B−V**: a star's colour as a number. About −0.3 is blue-white, 0.65 is the Sun, 2 is deep orange.

**Declination**: latitude on the sky, from −90° to +90°.

**Ecliptic**: the Sun's path through the stars over a year. The Moon and planets stay near it.

**Elongation**: how far something is from the Sun, as an angle.

**Ephemeris**: a table, or here a set of formulas, of where things are at given times.

**Equinox**: where the ecliptic crosses the celestial equator. Right ascension is counted from the March
one.

**HIP**: a star's number in the Hipparcos catalog.

**Hour angle**: how long ago (as an angle) something crossed due south.

**J2000**: the sky's coordinates as they were at the start of 2000. All catalogs use them.

**Limb**: the edge of the disc of the Sun, the Moon or a planet. *Limb darkening* is that the edge looks
darker than the middle.

**Magnitude**: brightness. Smaller is brighter. Sirius is −1.5, the faintest stars you can see are about
6.

**Meridian**: the line from north to south through straight up. Things are highest when they cross it.

**Nutation**: a small nod of the Earth's axis every 18.6 years.

**Obliquity**: the tilt of the Earth's axis, about 23.4°.

**Parsec**: 3.26 light years.

**Phase angle**: the angle between the Sun and us as seen from the object. 0 means fully lit.

**Precession**: the slow wobble of the Earth's axis, one turn in 26,000 years.

**Radiant**: the point a shower's meteors seem to come from.

**Refraction**: the air bending light, which lifts things near the horizon by half a degree.

**Right ascension**: longitude on the sky, in degrees or in hours (24 hours are 360°).

**Sidereal time**: which way the Earth is turned against the stars.

**Terminator**: the line between day and night on the Moon or a planet.

**Transit**: crossing the meridian, which is when something is highest.

**UT, TT, ΔT**: time by the Earth's rotation, time by atomic clocks, and the difference.

**Zenith**: straight up.

**ZHR**: zenithal hourly rate, how many meteors an hour you'd see in a perfect sky.

## The code

**APK**: the file an Android app is installed from.

**Atlas**: many small pictures packed into one large one, here the names on the sky.

**Alpha**: how solid a colour is, from 0 (invisible) to 1.

**Commit**: a saved version of the code.

**Composable**: a function that describes part of a screen. See [The app](App-guide.md#compose-in-short).

**Coroutine**: work that can wait without holding up everything else.

**dp**: a size that looks the same on every phone. 160 dp are about an inch.

**Field of view (fov)**: how much of the sky is on screen, in degrees across the shorter side. Smaller
means zoomed in.

**Fragment**: a pixel being coloured by a shader.

**Gradle**: the program that builds the app. `gradlew` starts it.

**GLSL**: the language shaders are written in.

**Mesh**: a list of vertices in the GPU's memory.

**Mipmaps**: smaller copies of a picture, used when it's shown small.

**Pass**: a class that draws one part of the picture.

**Premultiplied**: a colour that has been multiplied by its alpha already.

**R8**: the tool that makes release builds smaller.

**Shader**: a program that runs on the GPU.

**Smoothstep**: a soft step from 0 to 1.

**Texture**: a picture in the GPU's memory.

**Uniform**: a value a shader gets from Kotlin.

**Vertex**: a corner point.

**Warp**: how fast the view is diving in on something, from 0 to 1. It makes the stars streak.

**Workflow**: something GitHub does by itself after a push. They're in `.github/workflows/`.
