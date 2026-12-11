# Smart TV Safety · تي في سيفتي

A free, open-source Android app that turns a tablet into a TV that watches the distance. It plays a video full screen, and
when someone sits too close the screen dims in steps and finally switches off. Two modes: **children only**
(an on-device age estimate decides who counts) or **everyone**.

**[Download the latest APK](https://github.com/yasergmover-sudo/tv-safety/releases/latest)** · 106 MB ·
Android 8.0+ · front camera · landscape tablet

> **Experimental. Not tested on a device.** Nobody has run this on a physical tablet yet, so treat it as a
> prototype to try, not a finished product. It is not a safety guarantee.

| Safe | Dimming | Screen off |
|---|---|---|
| <img src="docs/screenshots/safe.png" width="280" alt="Safe distance"> | <img src="docs/screenshots/dim.png" width="280" alt="Dimming"> | <img src="docs/screenshots/off.png" width="280" alt="Screen off"> |

| Settings | Update available |
|---|---|
| <img src="docs/screenshots/settings.png" width="280" alt="Settings"> | <img src="docs/screenshots/update.png" width="280" alt="Update available"> |



The pictures above are renders of the app's UI code over a placeholder background with example numbers, not
device captures. Distance and age are estimates: the age model was checked on a set of 48 images (15 of 15
children flagged, 0 of 33 adults), a small offline sample rather than a measure of real-world accuracy.

## What it does

- Full screen video from a file on the tablet, or a built-in demo clip.
- The front camera finds faces on the device and a gauge shows the estimated distance in cm.
- Too close: a dark overlay dims the video in steps. Closer still, and the app shows a full black
  "screen off" view and pauses the video. Move back and it comes back. It never touches the tablet's
  power or brightness settings.
- **Children only** or **everyone** mode. In children-only mode an on-device age model decides whether the
  person in front of the screen counts.
- If the camera loses the face (someone walked away, or a face is so close it fills the frame) the app
  holds the last state for 2 seconds, then eases back to normal over a few seconds.
- **Low-light warning**: in a dark room the camera may not see a face at all. When the scene stays dark and no face is found for a few seconds, a small amber chip says the protection may not be working, so the screen never looks protected while it is blind.
- Sensitivity setting: drag the slider or type the exact number (0.60 to 1.60). Also a hide-the-controls option and a guard for slow devices.
- Checks GitHub Releases for a newer version and installs it from inside the app.

## Install

1. Download `SmartTVSafety-universal.apk` from the [latest release](https://github.com/yasergmover-sudo/tv-safety/releases/latest).
2. Open the file. Android asks once to allow installs from this app or browser.
3. Install, open, and grant the camera permission.

Every release is signed with the same key, so a new version installs over the old one.

There is also a one-page Arabic site with the same download button: <https://yasergmover-sudo.github.io/tv-safety/>

## Privacy

- No picture is shown, saved or sent. Frames are analysed in memory, on the device.
- `CAMERA` is used on the device only.
- `INTERNET` is used for one thing: checking GitHub Releases for a newer version, and downloading it when you
  tap the button. Nothing else leaves the tablet.
- `REQUEST_INSTALL_PACKAGES` lets the app start the installer for an update.

## Requirements

- Android 8.0 (API 26) or newer, on arm64-v8a or armeabi-v7a.
- A front camera.
- A tablet in landscape. The layout is built for a wide screen.

## Build from source

Needs JDK 17, Android SDK platform 34 with build-tools 34.0.0, and Gradle 8.7.

```bash
scripts/fetch_model.sh                      # downloads the 57 MB age model and checks its sha256
echo "sdk.dir=/path/to/android-sdk" > local.properties
gradle :app:testDebugUnitTest :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign it with zipalign and apksigner using your
own key.

`.github/workflows/build.yml` runs the tests and the release build on every push and uploads the unsigned APK as
a workflow artifact.

## More

- [SPEC.md](SPEC.md) — how the detection and the dimming work, and where they stop being accurate.
- [DESIGN.md](DESIGN.md) — the screen layout and colours.
- [CHANGELOG.md](CHANGELOG.md) — what changed in each version.

## Third party

Face detection: Google ML Kit (bundled model). Age model: `dima806/fairface_age_image_detection` (Apache-2.0)
via the onnx-community ONNX conversion, trained on FairFace (CC BY 4.0). Runtime: ONNX Runtime (MIT). The full
notice is in `app/src/main/assets/NOTICE.txt`.

## Licence

MIT. See [LICENSE](LICENSE).
