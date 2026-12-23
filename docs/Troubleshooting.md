# Troubleshooting

## In pointing mode the sky doesn't line up

The phone's compass is the usual cause. To fix it:

1. Move away from metal and magnets: cars, railings, speakers, magnetic phone mounts and some
   cases with magnetic clasps.
2. Wave the phone in a slow figure of eight a few times. This recalibrates the compass.
3. If it's still off, tap **Line up**, point at the Moon or a bright star you know, and drag
   sideways until Zenith's one sits on top of the real one. Tap **Done**.

Small errors of a few degrees are normal for phone compasses. Lining up lasts until you close
Zenith, because the error changes from place to place.

## The view shakes or lags in pointing mode

Zenith smooths the sensors so the sky stays still when you do. If it feels slow to follow, it
usually means the phone is reporting jumpy readings. Calibrating (above) helps. Battery saver
halves the frame rate, so turn it off for the smoothest movement.

## There's no compass button

Your phone doesn't have the rotation sensor that pointing mode needs. Drag and pinch to explore
instead; everything else works the same.

## No location / "Locating…" doesn't finish

- Check that location is turned on in Android's quick settings.
- Indoors, a fix can take a while. Zenith waits 15 seconds and then uses the last known location.
- If your phone has no network location (some de-Googled phones), choose a place by hand in
  **Location** or type in coordinates. Place search uses Android's Geocoder, which some phones
  don't have; coordinates always work.

## "Zenith can't draw the sky" or "Zenith stopped working"

Zenith needs OpenGL ES 3.0, which very old or unusual devices may not have. If you see one of these
messages, tap **Copy details**, then **Open GitHub**, and paste them into the issue. They name your
phone, its Android version and graphics chip, and what went wrong. Your location isn't in them.

## Reporting anything else

**Settings › Report a problem** gives you the same details to copy. Nothing is sent by itself.

## A planet isn't exactly where another app says

Zenith's positions are good to a few arcseconds for the Moon and Sun and a few
arcminutes at worst for Jupiter and Saturn (see [Accuracy](Accuracy.md)). That's far closer than
you can see by eye, but you might notice it at the deepest zoom.

## Updates won't install

- "App not installed": the APK was signed with a different key (for example, a build you made
  yourself). Uninstall Zenith and install the release.
- The update button does nothing: allow Zenith to install apps in **Settings › App updates ›
  Allow Zenith to install updates**.
