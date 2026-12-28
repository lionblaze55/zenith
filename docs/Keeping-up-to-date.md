# Keeping up to date

Zenith has no server and nothing that expires, so it keeps working if you leave it alone. The
libraries and build tools it's made with do move on, though, and small steps are easier than one
big one after a few years.

| How often | What to do | How long |
|---|---|---|
| Monthly | merge the updates Dependabot suggests ([below](#monthly-updates)) | 10 minutes, usually |
| When someone reports a problem | [Fixing problems](Fixing-problems.md#reading-a-bug-report) | |
| Yearly, when a new Android comes out | try Zenith on it | an hour |
| Every few years | look at [targetSdk](#targetsdk) and the [sky data](#sky-data) | an afternoon |

If you leave it alone for years, the installed app goes on working. Building it again takes the versions
in `gradle/libs.versions.toml`, which stay available, so the code still builds as it did. Update in steps
from there.

## Monthly updates

Every version is in one file, `gradle/libs.versions.toml`. Once a month
[Dependabot](https://docs.github.com/en/code-security/dependabot) opens a pull request that raises
the ones with something newer, and another for the GitHub actions.

1. Wait for the **Build** check on the pull request. It builds the app and runs the tests.
2. If it's green, merge it. The **Screenshots** workflow then draws every screen again; look
   through them on the `screenshots` branch.
3. If it's red, open the check to see why. The usual reasons:
   - *"requires … to compile against version 38 or later"*: raise `compileSdk` in
     `app/build.gradle.kts`. That only makes newer Android features available. It doesn't change
     how the app behaves.
   - *"Minimum supported Gradle version is …"*: run
     `./gradlew wrapper --gradle-version <version>` twice and commit the result.
   - One library is broken: in the pull request, put that line back to the old version and leave
     the rest.
4. Try the app on your phone before making a release from it.

Compiler warnings about something being deprecated can wait, but fix them when you see them. At
the time of writing there are none, so a new one stands out.

## targetSdk

`targetSdk` is different from `compileSdk`: raising it tells Android that Zenith is ready for
that version's new rules, so it can change how the app behaves. Nothing forces it for an app
that's installed from GitHub. Before raising it, read Google's list of behaviour changes for that
version and test on a phone.

Going from 35 to 36, for example, Android stops keeping apps in portrait on tablets and unfolded
foldables. Pointing mode assumes portrait (`sky/Orientation.kt`), so that needs changing first.

## The signing key

This is the one thing that can't be replaced. Without it, nobody who has Zenith can ever update
it. Keep the keystore and its passwords in at least two places. See
[Releasing](Releasing.md#signing).

## Sky data

The stars, drawings and maps are already in the repository, so building the app never downloads
them. `tools/data/build_assets.py` makes them again from their sources, each pinned to an exact
version with a checksum. See [Sky data](Sky-data.md).

What will go out of date, slowly:

- The planets' positions are made for 1800 to 2050 (see [Accuracy](Accuracy.md)).
- Meteor shower dates are typical ones, not worked out for each year.
- New star names are approved from time to time. Take a newer version of Stellarium's data to get
  them.
