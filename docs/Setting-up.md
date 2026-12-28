# Setting up

This page takes you from a computer with nothing on it to a change of your own running on your
phone. Allow an hour or so, most of it downloads.

## What you need

- A computer with Windows, macOS or Linux, 8 GB of memory or more and about 15 GB of free space.
- [Android Studio](https://developer.android.com/studio), the latest stable version. It brings
  everything else: the Android SDK, Java and Gradle.
- [Git](https://git-scm.com/downloads). Android Studio offers to install it if it's missing.
- An Android phone with version 8.0 or newer, and its USB cable. The emulator works too, but it
  has no sky to point at and draws slowly.

[Python](https://www.python.org/downloads/) is worth having as well. The app doesn't need it, but
the website, the sky data and the docs check do.

## Get the code

In Android Studio, choose **Clone Repository** on the welcome screen (or **File › New › Project from
Version Control**) and give it the address:

```
https://github.com/lionblaze55/zenith.git
```

Say yes when it asks whether to trust the project. The first time, it downloads the libraries
Zenith uses, which takes a few minutes. Wait for the progress bar at the bottom to finish before
doing anything else. If it asks to install a missing SDK, let it.

## Run it on your phone

1. On the phone, open **Settings › About phone** and tap **Build number** seven times. That turns
   on **Developer options**.
2. In **Developer options**, turn on **USB debugging**.
3. Plug the phone in and allow the computer when it asks.
4. In Android Studio, pick your phone in the toolbar and press the green **Run** button.

Google's page about [running on a device](https://developer.android.com/studio/run/device) covers
drivers for Windows and connecting over Wi-Fi.

What gets installed is called **Zenith debug**. It's a separate app, so it can sit next to the real
Zenith and has its own settings. It's also slower than a release, because it isn't optimised.

## Your first change

Make the ground a different colour:

1. Press Shift twice, type `GroundPass` and open `GroundPass.kt`.
2. Find this line, near the bottom:
   ```
   vec3 dayc = vec3(0.10, 0.115, 0.105);
   ```
   It's the ground's colour by day: how much red, green and blue, each from 0 to 1.
3. Change it to a desert:
   ```
   vec3 dayc = vec3(0.30, 0.20, 0.12);
   ```
4. Press **Run**. In Zenith, look at the horizon by day. (At night, open **Time** and drag to noon.)

That part of the file is a *shader*, a small program that runs on the phone's graphics chip.
[How to change things](How-to-change-things.md) has more changes like this one, from colours to whole
new pages, and [Graphics](Graphics-guide.md) explains shaders.

To put it back, right-click the file and choose **Git › Rollback**.

## Keep your change

Git remembers versions of the code. A *commit* is one saved version with a note about what changed.

| To | Type this in Android Studio's Terminal |
|---|---|
| see what you've changed | `git status`, then `git diff` |
| throw away changes to a file | `git restore path/to/File.kt` |
| throw away every change | `git restore .` |
| save a version | `git add -A`, then `git commit -m "Desert ground"` |
| send it to GitHub | `git push` |
| get what's on GitHub | `git pull` |
| see past versions | `git log --oneline` |
| look at an old one | `git checkout <the code next to it>`, and `git checkout main` to come back |
| undo a version you've sent | `git revert <the code next to it>`, then push |

Commit often, one change at a time, with a note that says what's different for whoever uses the
app. When something breaks, small commits make it easy to see which one did it.

Before you push, run the tests:

```
./gradlew :sky:test testDebugUnitTest
python tools/docs.py
```

(On Windows it's `gradlew` instead of `./gradlew`.) GitHub runs the same checks after every push
and emails you if they fail. [Building and testing](Building-and-testing.md) says what each one
covers.

Nothing you push reaches people's phones until you make a release. See [Releasing](Releasing.md).

## What's in the folders

| Folder | What's in it |
|---|---|
| `app/` | the Android app: screens, buttons, sensors, settings |
| `sky/` | everything about the sky: positions, star catalog, drawing |
| `docs/` | this wiki |
| `site/` | the website |
| `tools/` | scripts for the sky data, releases and docs |
| `gradle/` | which versions of which libraries are used |
| `.github/` | what GitHub does by itself: tests, releases, website |

[How the code is laid out](Architecture.md) goes through `app/` and `sky/` file by file.

## If Kotlin is new to you

You can get a long way by copying what's there. To learn it properly, in this order:

1. [Kotlin tour](https://kotlinlang.org/docs/kotlin-tour-welcome.html): the language, in an
   afternoon.
2. [Jetpack Compose tutorial](https://developer.android.com/develop/ui/compose/tutorial): how screens
   are made. Then read [The app](App-guide.md).
3. [Learn OpenGL](https://learnopengl.com/Getting-started/Hello-Triangle), the chapters under Getting
   Started: how drawing works. It uses C++, but the shaders are the same. Then read
   [Graphics](Graphics-guide.md).

In Android Studio, Ctrl+click (Cmd+click on a Mac) on any name goes to where it's defined, and
Ctrl+Q (F1 on a Mac) shows its description. Every class and function that isn't obvious has one.

## Without a computer

You can edit files on GitHub itself: open one and press the pencil. After each commit the **Build**
workflow makes a debug APK. Open its run under the **Actions** tab and download
`zenith-debug-apk` at the bottom. Each of those is signed with a different key, so remove the last
Zenith debug from your phone before installing the next.
