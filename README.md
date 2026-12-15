<p align="center">
  <img src="docs/brand/banner.png" alt="Smart TV — شاشة تلفزيون تحمي عين طفلك" width="100%">
</p>

# Smart TV · تي في سيفتي

A free, open-source Android app that turns a tablet into a TV that watches the distance. It plays a video
full screen, and when someone sits too close the screen dims in steps and finally switches off. It also
speaks: recorded Arabic lines that ask the child to move back, with a countdown before the screen goes dark.

**[Download the latest APK](https://github.com/yasergmover-sudo/tv-safety/releases/latest)** · version 0.4.13 ·
Android 8.0+ · front camera · landscape tablet or phone

> **Experimental. Not tested on a physical device.** Nobody has run this on real hardware yet, so treat it as a
> prototype to try, not a finished product. Distance and age are estimates, and it is not a safety guarantee.

<p align="center">
  <img src="docs/brand/icon.png" alt="Smart TV icon" width="120">
</p>

## What it does

- **Distance dimming.** The front camera measures how wide the largest face is; the screen dims as it grows
  and turns off when the child is very close. Nothing else is measured.
- **Two modes.** Everyone, or children only, where an on-device age model decides who counts.
- **Spoken warnings.** Fifteen recorded Arabic lines in three stages, in a playful or a serious voice, with a
  countdown before the screen turns off and a praise line when the child backs away. One switch turns it off.
- **Camera-covered alert.** If the lens is covered or the camera permission is gone, the app says so out loud
  and shows it on screen, instead of looking like it is protecting a screen it cannot see.
- **Low-light warning.** In a dark room where the camera cannot see, a small amber chip says the protection
  may not be working.
- **Updates that arrive by themselves.** The app checks once a day, compares version codes, checks the
  release signer before downloading, downloads in the background, and then one tap opens Android's own
  install prompt. No browser, no uninstalling.
- **Sensitivity** from 0.60 to 1.60, typed or slid, saved.
- **A bar that folds away** behind a small arrow, so nobody changes the mode by accident while watching.

## Screenshots

Renders of the real UI code with a placeholder video and example numbers, not device captures.

| Safe | Dimming | Screen off |
|---|---|---|
| ![safe](docs/screenshots/safe.png) | ![dim](docs/screenshots/dim.png) | ![off](docs/screenshots/off.png) |

| Settings | Update ready | Menu |
|---|---|---|
| ![settings](docs/screenshots/settings.png) | ![update](docs/screenshots/update.png) | ![menu](docs/screenshots/menu.png) |

| Loading screen | Dark room warning | Phone |
|---|---|---|
| ![loading](docs/screenshots/loading.png) | ![low light](docs/screenshots/low-light.png) | ![phone](docs/screenshots/phone.png) |

## Install

Download the APK for your device from the [latest release](https://github.com/yasergmover-sudo/tv-safety/releases/latest):
`arm64`, `arm32`, `x86_64`, or `universal` if you are unsure. Android will ask once to allow installs from
this app. Every build is signed with the same key, so new versions install over old ones — and the app's own
updater checks the signer before it offers an update, so it can never hand you one that would need an uninstall.

## Privacy

The camera is analysed on the device only. No picture is shown, saved or sent, and nothing about the child is
recorded or counted. The app has no accounts and no server. `INTERNET` is used only to ask GitHub for the
latest release and to download it; `CAMERA` and `REQUEST_INSTALL_PACKAGES` cover the rest. See
[SPEC.md](SPEC.md) for the details and the limits.

## Known limits

- Distance is estimated from face size, age from a model. Both are approximations.
- Real-device behaviour — camera, dimming, audio, the installer — has not been verified by the author.
- The spoken warnings, the countdown and the camera-covered detection are reasoned and unit tested, not heard.
- Arabic (Egyptian) interface, right-to-left. Landscape.

## Build

Needs JDK 17, Android SDK platform 34 with build-tools 34.0.0, and Gradle 8.7.

1. `scripts/fetch_model.sh` — downloads the 57 MB age model and checks its SHA-256.
2. `echo "sdk.dir=/path/to/android-sdk" > local.properties`
3. `gradle :app:testDebugUnitTest :app:assembleRelease`
4. Sign the unsigned APK with `zipalign` and `apksigner` using your own key.

Icons are generated from one brand image: `python3 tools/make_icons.py docs/brand/icon.png`.

## Third party

Face detection: Google ML Kit (bundled model). Age model: dima806/fairface_age_image_detection (Apache-2.0)
via onnx-community ONNX conversion, trained on FairFace (CC BY 4.0). Runtime: ONNX Runtime (MIT). See
[app/src/main/assets/NOTICE.txt](app/src/main/assets/NOTICE.txt).

Design notes: [DESIGN.md](DESIGN.md) · changes: [CHANGELOG.md](CHANGELOG.md) · licence: [LICENSE](LICENSE).
