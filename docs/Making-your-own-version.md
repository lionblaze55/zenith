# Making your own version

Zenith is free software, so you can change it, give it another name and pass it on. Here's what to
change so that your version is its own app, with its own updates.

## The license

The code is under the [GPL, version 3](../LICENSE). If you give your version to anyone, you have to
give them its source code too, under the same license, and keep the notices of who wrote what. A
public repository on GitHub is enough.

The star data, pictures and fonts have licenses of their own. Keep the [credits](Credits.md) and the
list in `AboutPage.kt`.

## The app's identity

Android tells apps apart by their application ID. With a new one, yours installs next to Zenith
instead of replacing it. Use a name you own backwards, or your GitHub address, and never change it
once people have the app.

```diff
@@ app/build.gradle.kts @@
-        applicationId = "io.github.lionblaze55.zenith"
+        applicationId = "io.github.yourname.yourapp"
```

Leave `namespace` as it is. It's only for the code, and changing it means changing every file.

The updater has to look in your repository, or it will offer your users Zenith's releases:

```diff
@@ AppUpdater.kt @@
-    const val REPO = "lionblaze55/zenith"
+    const val REPO = "yourname/yourapp"
```

That also moves the link to the changelog and the one for reporting problems.

The name under the icon:

```diff
@@ app/src/main/res/values/strings.xml @@
-    <string name="app_name">Zenith</string>
+    <string name="app_name">Your app</string>
```

The name also appears in sentences on some screens. Search the project for `Zenith` to find them. The
links to the website and to Ko-fi are at the bottom of `SettingsPage.kt`.

## The icon

The icon is three drawings in `app/src/main/res/drawable/`:

- `ic_launcher_background.xml`, the background;
- `ic_launcher_foreground.xml`, the star;
- `ic_launcher_monochrome.xml`, a one-colour version for phones with themed icons.

To make them from a picture, right-click `res` in Android Studio, choose **New › Image Asset**, and
keep the name `ic_launcher`. Phones cut icons into different shapes, so keep what matters within the
middle two thirds.

The same star is drawn in code on the first screens (`ZenithMark` in `Welcome.kt`), and is
`site/assets/icon.svg` on the website.

## The signing key

Every release has to be signed with a key only you have. Android refuses an update signed with
another one, so if you lose it, nobody can update.

```
keytool -genkeypair -v -keystore yourapp.jks -alias yourapp -keyalg RSA -keysize 4096 -validity 20000
```

`keytool` comes with Java. If your computer can't find it, use the Terminal in Android Studio. Keep
the file and its password in two safe places, and never commit it. (`.gitignore` leaves out `.jks` and
`.keystore` files, in case you forget.) [Releasing](Releasing.md#signing) says how to use it.

## GitHub

- **Settings › Actions › General › Workflow permissions**: read and write, so the workflows can publish
  releases and the website.
- **Settings › Pages**: deploy from the branch `gh-pages`, once the Website workflow has run.
- The website takes your repository's name by itself, but its words are Zenith's. They're in
  `site/pages/` and `site/template.html`.

## Taking changes from Zenith

If you want Zenith's later changes as well, tell git where it is once:

```
git remote add zenith https://github.com/lionblaze55/zenith.git
```

and from then on:

```
git fetch zenith
git merge zenith/main
```

The fewer files you've changed, the easier that is. New things in files of their own never clash.
