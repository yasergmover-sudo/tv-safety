# Smart TV Safety

Android tablet app that plays a video full screen like a TV and protects children's eyes. The front camera finds
faces; when someone gets close the screen dims in steps and finally turns off. Two modes: **children only** or **everyone**.
Arabic (Egyptian) interface, right-to-left.

> Prototype for a school project. Distance is an estimate from face size and age is an estimate from a model.
> It is not a safety guarantee. Not yet verified by the author on a physical tablet.

## What's new in 0.4.3
A full visual redesign (see [DESIGN.md](DESIGN.md) and [CHANGELOG.md](CHANGELOG.md)): distance gauge ring, wide status dock
with a mode switch, new mint / amber / coral status colours, a clearer "screen off" view, wider settings and update cards.

## Screenshots
Preview renders of the app UI code over a placeholder background with example numbers (not device captures).

| Safe | Dimming | Screen off |
|---|---|---|
| ![safe](docs/screenshots/safe.png) | ![dim](docs/screenshots/dim.png) | ![off](docs/screenshots/off.png) |

| Settings | Update available |
|---|---|
| ![settings](docs/screenshots/settings.png) | ![update](docs/screenshots/update.png) |

## Features
- Full screen video from the tablet or a built-in demo clip.
- Distance gauge in cm; dims in steps and turns the screen off when too close.
- Children-only or everyone mode (on-device age estimate; the camera image is never stored or sent).
- Sensitivity setting, hide-controls option, slow-device guard.
- In-app update check against GitHub Releases (the only use of the network).

## Privacy
No picture is shown, saved or sent. The INTERNET permission is used only to check GitHub Releases for a newer version
and to download it when you tap the button. CAMERA is used on the device only. REQUEST_INSTALL_PACKAGES lets the app start the install of an update.

See [SPEC.md](SPEC.md) for how it works and its limits.

## Install
Download the universal APK from the latest GitHub release and open it. Android will ask you to allow installs from this app/browser once.
All builds are signed with the same key, so new versions install over old ones.

## Build (unsigned)
Needs JDK 17, Android SDK platform 34 + build-tools 34.0.0, Gradle 8.7.
1. `scripts/fetch_model.sh`  (downloads the 57 MB age model, checks sha256)
2. `echo "sdk.dir=/path/to/android-sdk" > local.properties`
3. `gradle :app:testDebugUnitTest :app:assembleRelease`
4. Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign with zipalign + apksigner using your own key.

## Third party
Face detection: Google ML Kit (bundled model). Age model: dima806/fairface_age_image_detection (Apache-2.0) via
onnx-community ONNX conversion, trained on FairFace (CC BY 4.0). Runtime: ONNX Runtime (MIT). See app/src/main/assets/NOTICE.txt.
