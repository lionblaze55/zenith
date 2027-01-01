# Changelog

## 1.7.0

New

- **Learn:** ten short lessons that you do on the sky itself. Get to know the gestures and buttons, find
  north or south by the stars, meet Orion, the Summer Triangle and the planets, and see why the Moon
  changes. Two of them are quizzes. Each one uses your own sky, and picks an evening when everything in
  it is up.
- Constellations tell their story on their card, under the arrow. They were always meant to, but the
  stories had been left out of every version so far.

Fixed

- Saturn's rings were the wrong way round: their far side passed in front of the planet and their near
  side behind it.
- The line in **Tonight** that shows when the Moon is up could fill the whole night, or leave a speck at
  the edge, when the Moon was down.
- With the time panel open, tapping **Now** at the top of the screen only closed the panel.
- Words on the bottom bar and the time panel no longer break in two on small phones with large text.

Better

- Crash reports from **Settings › Report a problem** name the real places in the code, so bugs are
  easier to track down.
- The wiki has a developer guide, for anyone who wants to change Zenith or make their own version.

## 1.6.1

Fixed

- On phones with a sharp screen, constellations had no names, and many nebulae and clusters had
  none either. Zenith ran out of room for them and left them out without saying so.
- A constellation's name now stays on screen for as long as you can see the constellation. It used
  to disappear when the middle of the constellation was off the edge.
- The smaller constellations are named at the normal zoom on every phone. Phones with a wide camera
  hid them.

Better

- **Layers** is grouped under headings, so it's clear that *Names* is for the constellations and
  *Star names* for the stars.
- The Label size slider changes the names as you drag it.
- Starts faster, because names are only drawn when they're needed.

## 1.6.0

New

- If Zenith can't draw the sky, it says so and why, instead of showing a black screen. If it
  crashes, it tells you what went wrong the next time you open it.
- **Settings › Report a problem** copies the details that help with fixing a bug. Your location
  isn't in them, and nothing is sent by itself.
- 80 more stars have names, all from the International Astronomical Union's list.

Fixed

- If a constellation drawing or a large planet map couldn't be loaded, Zenith kept redrawing the
  sky the whole time, which used up battery.

Better

- Built with current versions of everything (Kotlin, Compose, the Android build tools). They were
  two years old.

## 1.5.1

Fixed

- The ground went see-through and came back as you looked up and down. It depended on whether the
  Sun or Moon happened to be near the screen.
- While pinching, the spot under your fingers slowly slid to one side. It now stays put.

Better

- Smoother, and easier on the battery: the sky takes about a third less work to draw. It also stops
  redrawing constantly behind Search, Settings and the other full pages.
- A smaller download.
- The code is reorganised so it's easier to follow and change.

## 1.5.0

New

- **Line up** in pointing mode: if the compass is off, drag the sky sideways until it matches the
  real one. Zenith also says when the phone reports that its compass needs calibrating.
- While pointing at something you've picked, the card says which way to turn, and **Take me
  there** flies to it instead. (The old **Show me** button did nothing in pointing mode.)
- Search, Time and Layers stay on screen while an object's card is open.
- A night vision button on the main screen.
- Tap the date or the clock in the time panel to choose one exactly.
- Tap an object's rise, highest or set time to see the sky then. If it's below the horizon,
  **See it up** goes to when it's highest.
- A running time-lapse can be paused from the top of the screen.
- **Gestures and tips** in Settings, and **Reset layers and look** in Layers.

Fixed

- The "Following" chip covered the date and the Now button when you moved through time.
- Tapping the selected object closed its card, which also got in the way of double-tapping.
- Closing a star's card while zoomed deep into it left you with an almost empty sky. It now
  zooms back out.
- Search and Tonight could arrive at the deep zoom left over from the last object.
- A place you picked could be replaced by the phone's location a few seconds after opening.
- "Use my location" says so when it's refused or can't find you, and the location is checked
  again when you come back after an hour or more.
- Coordinates can be typed with a minus sign on every keyboard, and with a decimal comma.
- Label size changes straight away instead of the next time Zenith opens.
- Stars in Search were all drawn orange; each now has its own colour, and the Moon its phase.
- Planets that are hidden or too faint to see can no longer be tapped by accident.
- Back from Location returns to Settings if that's where you came from.
- The sky dims less behind the Time and Layers panels, so you can see what you're changing.
- Turning pointing off for a moment no longer changes the "Start by pointing" setting.
- Bigger close, back and details buttons.

## 1.4.0

- Zenith opens at about the same field of view as your phone's camera (read from the camera, no
  permission needed), so holding the phone up, the sky on screen lines up with the real one at
  a natural size. Before, it opened on a much wider, fisheye-like view.
- Pinch out for the wide fisheye view of the whole sky, as before.
- A Reset zoom button appears whenever you've zoomed in or out, and glides back to the natural
  view. Turning pointing on from a wide view also comes back to it.

## 1.3.1

- Removed the to-scale Sun and Earth that appeared beside an object after Zoom. Objects still
  land bigger the bigger they really are.
- At deep zoom, the Milky Way behind a planet no longer shows soft blobs.

## 1.3.0

- Zoom shows how big things are: stars and planets land at a size that grows with how big they
  really are (Betelgeuse lands far bigger than Sirius, Jupiter bigger than Mercury), and the Sun
  or the Earth grows in beside them, drawn to the same scale.
- The Sun up close looks like the Sun: gold, darker towards the edge, with small sunspot groups
  in two bands, drawn the same way as every other star. Before, it was a flat white disc.
- A sharper Milky Way: the photograph is sharpened, and when it's magnified it gets fine dust,
  star-cloud texture and a grain of faint stars where it's brightest.

## 1.2.0

- Zoom into a star: keep zooming on a selected star and the rest of the sky fades away, leaving
  the star as a glowing sphere generated from its temperature, size and type. It replaces the
  separate close-up screen; it's all one zoom now.
- Zoom flies there: the view pulls back while turning to a faraway object, then dives in with
  the stars streaming past, and settles with the whole thing in view (Saturn with its rings, a
  star with its glow). Search results and Follow fly the same way.
- Pinch zooms much deeper (to 0.002°), into the detail of the large planet maps.
- A quick pinch keeps gliding for a moment, like a flick does.
- The selection ring locks on, closing in as you pick something.
- Switching pointing mode on or off glides to the new view instead of jumping.
- The large planet maps fade in instead of popping in.

## 1.1.1

- The size comparison under a giant star's close-up stays inside its card, and shows the giant
  as a glowing edge next to the Sun.

## 1.1.0

- Close-ups: fly to any star, the Sun, the Moon or a planet. Planets and the Moon use their real
  maps. Stars are generated from their temperature, size and type (granulation, starspots, a
  corona), from the Sun's fine grain to Betelgeuse's huge cells. A card shows the key numbers and
  the object next to the Sun or the Earth to scale.
- The sky and the close-ups share one star colour scale, the same planet lighting and the same
  card layout. A close-up opens on the view you had from Earth before flying in.
- Sharper maps: the Moon, Jupiter and Saturn at 4096 pixels (Neptune at 2048) load when you zoom
  in close, and the everyday maps are twice as sharp. Jupiter and Saturn are new Cassini and
  Juno maps.
- Follow: keep a star, planet or constellation in view as the sky turns, even in time-lapse. It
  sits in the clear sky above the card. Drag to let go.
- Double-tap an object to follow and zoom in on it, or empty sky to zoom in there.
- Pinch zooms around your fingers.
- Constellations get **Frame**, which fits the whole figure on screen.
- Star cards show temperature and size, and describe the star the same way its close-up does.
- Stars have a softer glow, keep more colour when bright, and (optionally) faint diffraction
  spikes.
- Bright planets no longer wash out to white in the middle at high zoom.

## 1.0.1

- Tonight works out the night from the place itself, so sunset, darkness and sunrise are right
  even when the phone is set to another time zone or you've picked a faraway place.
- Search shows what's up now as soon as it opens.
- The place name at the top of the sky gets more room before it's shortened.
- Centring and zooming on an object allow for refraction, so planets and the Moon land in the
  middle of the screen at high zoom.
- Constellation cards show what the name means.

## 1.0.0

The first release.

- The whole sky in real time: about 99,000 stars coloured by temperature, a photographic Milky
  Way, the Sun, the Moon with its real phase and face, and the planets as lit globes, with
  Saturn's rings at their current tilt.
- The 88 constellations with stick figures, names, boundaries, traditional drawings and their
  stories.
- 1,526 galaxies, clusters and nebulae, including all 110 Messier objects.
- Point your phone at the sky, or drag and pinch to explore, from the whole sky down to a
  hundredth of a degree.
- Daylight, twilight, moonlight, light pollution, haze and refraction near the horizon.
- Tap anything for its card: rise, transit and set times, where it is now, brightness, distance
  and more. Search by name, designation or catalog number, with an arrow to guide you.
- Time travel: drag through minutes to years, or play the sky as a time-lapse.
- Tonight: darkness and twilight times, the Moon, the planets you can see and upcoming meteor
  showers.
- Night vision mode, see-through ground, grids, the ecliptic and adjustable brightness.
- Works offline. No accounts, ads or tracking. Updates itself from GitHub releases, if you want.
