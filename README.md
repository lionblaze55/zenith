# Zenith

Zenith is a free and open-source night sky app for Android. Hold your phone up and it shows what
you're looking at: about 99,000 stars, a photographic Milky Way, the Sun, Moon and planets, the 88
constellations with their traditional drawings, and 1,500 galaxies, clusters and nebulae. It's
all calculated on your phone, so it works offline, with no account, ads or tracking.

**[Website](https://lionblaze55.github.io/zenith/)** ·
**[Download the latest APK](https://github.com/lionblaze55/zenith/releases/latest)** ·
**[Wiki](https://lionblaze55.github.io/zenith/wiki/)** ·
[Changelog](CHANGELOG.md)

<p>
  <img src="site/assets/shots/constellation.webp" width="220" alt="Orion selected on the winter sky">
  <img src="site/assets/shots/jupiter.webp" width="220" alt="Zoomed in on Jupiter">
  <img src="site/assets/shots/milkyway.webp" width="220" alt="The summer Milky Way">
</p>

Needs Android 8.0 or newer. No Google Play Services.

## Features

- **Point at the sky:** the phone's sensors aim the view, with true north from your location's
  magnetic declination. Or drag and pinch, from the whole sky down to 0.01°.
- **Stars:** 99,049 stars to magnitude 9.5, coloured by temperature, with more appearing as you
  zoom in. They dim near the horizon and fade in twilight, moonlight and light pollution.
- **The Milky Way:** Axel Mellinger's photographic all-sky panorama.
- **Sun, Moon and planets:** lit globes with real surface maps, sharper 4K maps for the Moon,
  Jupiter and Saturn when you zoom in. The Moon shows its phase and earthshine, and Saturn its
  rings, with shadows, at their current tilt.
- **Zoom into a star:** keep zooming on a star and the sky falls away, leaving a glowing sphere
  generated from its temperature, size and type, in the same colour as its dot.
- **Fly to anything:** Zoom dives across the sky to a star or planet, stars streaming past, and
  frames it whole, bigger for bigger things.
- **Constellations:** stick figures, names, IAU boundaries, Johan Meuris' drawings and the
  stories behind them.
- **Deep sky:** every Messier object and 1,400 more galaxies, clusters and nebulae.
- **Atmosphere:** daylight, twilight colours, moonlit sky, light pollution, refraction.
- **Learn:** short lessons you do on the sky itself: find north by the stars, meet Orion and the
  planets, see why the Moon changes, and two quizzes. They use your own sky, on an evening when
  everything in them is up.
- **Object cards:** rise, transit and set times, where it is now, brightness, distance, size,
  temperature, position and more. Follow an object to keep it in view as the sky turns.
- **Search** by name, Bayer or Flamsteed designation or catalog number, with an arrow to guide
  you in pointing mode.
- **Time travel:** drag through minutes to years, or play the sky as a time-lapse.
- **Tonight:** darkness and twilight, the Moon, visible planets and upcoming meteor showers.
- **Night vision:** everything turns red.
- **Updates:** checks GitHub for new versions and installs them in a tap. You can turn it off.

## Install

1. Download the APK from [releases](https://github.com/lionblaze55/zenith/releases/latest) on
   your phone and open it.
2. Let Zenith use your approximate location, or choose a place by hand.
3. Hold the phone up to the sky.

See [Getting started](docs/Getting-started.md) for more.

## Documentation

The [wiki](https://lionblaze55.github.io/zenith/wiki/) (the files in [docs/](docs/)) has two parts:

- **Using Zenith**, from [getting started](docs/Getting-started.md) to
  [troubleshooting](docs/Troubleshooting.md) and [how accurate it is](docs/Accuracy.md).
- **Developer guide**, for changing it: [setting up](docs/Setting-up.md),
  [how the code is laid out](docs/Architecture.md), [how to change things](docs/How-to-change-things.md)
  with worked examples, guides to the [graphics](docs/Graphics-guide.md) and
  [astronomy](docs/Astronomy-guide.md), [fixing problems](docs/Fixing-problems.md) and
  [releasing](docs/Releasing.md).

## Building

Open the project in Android Studio and press Run, or:

```
./gradlew assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
./gradlew :sky:test             # astronomy, catalog, search and renderer tests
```

The project is two modules: `sky/` is the astronomy, catalogs and OpenGL ES renderer in plain
Kotlin, and `app/` is the Android app. [Setting up](docs/Setting-up.md) goes through it step by step.

## Credits

Zenith stands on the work of the HYG database, Stellarium, d3-celestial, Axel Mellinger,
Johan Meuris, NASA and many map makers. Jean Meeus' *Astronomical Algorithms* is behind most
of the maths. Full list with licenses: [Credits](docs/Credits.md).

## Support

Zenith is free. If it's useful to you, you can [support it on Ko-fi](https://ko-fi.com/lionblaze55).

## License

GPL-3.0 for the code. Data, pictures and fonts keep their own licenses (see [Credits](docs/Credits.md)).
