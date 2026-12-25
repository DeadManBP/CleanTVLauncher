# Clean TV

An apps-only Android TV launcher. A grid of your installed apps, a clock, and a
Settings tile. No rows, no recommendations, no ads, no clutter.

Built for the Philips 65PFL5704/F7 A (Android 11 Google TV), and works on any
Android TV / Google TV device, API 21+.

## What it is

- **v1 (`app` on `main`):** app grid (Leanback + regular launchers, sorted A–Z),
  live clock, Settings tile, gunmetal gradient wallpaper, red focus ring.
- **v2 (`app2` on `cleantv-2.0`):** cohesive gunmetal glass UI with Crimson, Ice
  Blue, and Emerald accent themes, top-left clock + date, top-right weather &
  network speed stack, focused-app hero showcase, Now Playing media controls,
  frosted bottom dock, categorised App Drawer, Control Center quick overlay, and
  built-in **Check for CleanTV updates** installer.

## Install

Every push to `main` (v1) or `cleantv-2.0` (v2) builds permanently signed APKs
and publishes them to **GitHub Releases**.

- **From your phone (no PC needed):** Download the `.apk` from GitHub Releases,
  send it to the TV using **Send Files to TV** (or wireless ADB), and open it to
  install.
- **From a PC or Steam Deck via ADB:**

```
adb connect <TV-IP>:5555
adb install -r CleanTV-2.0-release-signed.apk
```

- **Updating CleanTV 2.0 directly on the TV:** Open **Settings -> Check for
  CleanTV updates** (or **Control Center -> Check for CleanTV updates**) to
  download and install future signed releases right on the TV.

## Set it as the home screen

Press **Home** on the remote and pick **Clean TV** when the TV asks which home
app to use. If it does not ask, force it:

```
adb shell cmd package set-home-activity "ca.cleantvlauncher2/.MainActivity"
```

## Go back

- Pressing Home and picking the Google TV launcher, or:
- `adb shell cmd package set-home-activity "com.google.android.tvlauncher/.MainActivity"`
- Or uninstall: `adb uninstall ca.cleantvlauncher2` — the stock launcher comes back.

## Build locally

Needs JDK 17 + Android SDK 34 and system Gradle (CI uses Gradle 8.9):

```
gradle :app2:assembleDebug
```

APK lands at `app2/build/outputs/apk/debug/app2-debug.apk`.

## CleanTV 2.0 development

CleanTV 2.0 is developed on the `cleantv-2.0` branch in the `app2` module. Its
debug channel uses `ca.cleantvlauncher2.dev` so it can sit alongside the release
channel (`ca.cleantvlauncher2`) or v1 (`ca.cleantvlauncher`). The dedicated
GitHub Actions workflow runs unit tests and Android lint, builds and verifies
both permanently signed APKs, uploads workflow artifacts, and publishes them to
GitHub Releases.
