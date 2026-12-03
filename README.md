# Smart TV Safety

An Android app that plays a video full screen like a TV, and uses the front camera to dim the screen in
steps - and finally turn it off - when someone sits too close. All face processing happens on the device.

Prototype for a school project. Distance is estimated from face size and age from a model, so both are
rough. It is not a safety guarantee.

## Features

- Plays any video full screen in a loop: the bundled demo or a video you pick from device storage.
- Dims the screen gradually as a face gets closer, turns it black when too close, and restores it when
  the person moves back.
- Two modes: children only, or everyone. In children mode an on-device age model decides who counts as
  a child; a face that is not classified yet is treated as a child (safety-first).
- Adjustable sensitivity in the settings panel.
- Works fully offline. The only network use is checking GitHub for a newer version.
- Built-in updater: downloads the new APK only after you confirm, and verifies its sha256 before
  installing.
- Interface in Egyptian Arabic. Requires Android 8.0 or newer.

## Screenshots

Preview renders produced from the app's own interface code, not screen captures from a device. The
video area is a placeholder, not a real video.

| Safe distance | Dimming as someone leans in | Screen off when too close |
| --- | --- | --- |
| ![Safe distance](screenshots/safe-distance.png) | ![Dimming as someone leans in](screenshots/dimming.png) | ![Screen off when too close](screenshots/screen-off.png) |

## Install

Download `SmartTVSafety-universal.apk` from the
[latest release](https://github.com/yasergmover-sudo/tv-safety/releases/latest), copy it to the device,
and open it with a file manager. Android will ask you to allow installs from that source. A front camera
is needed for the dimming to work; without one the app still plays video.

## How it works

- ML Kit finds faces in the camera frames, on the device. The size of a face in the frame gives a rough
  distance estimate (it assumes an average face width and a typical webcam field of view).
- The estimate is smoothed over time. Past a first threshold the dimming starts and deepens in steps;
  past a second threshold the screen goes black. Separate release thresholds keep it from flickering.
- In children mode, an ONNX age model (trained on FairFace) scores each tracked face on the device.
  Faces keep their scores while tracked, and the classifier re-runs only when due.

## Permissions and privacy

- `CAMERA` - to read camera frames for face detection. Frames are processed in memory only: they are
  never saved and never leave the device.
- `INTERNET` - only to check this repository's latest release and, if you accept, download the update.
  No accounts, no analytics in the app's own code. ML Kit may send anonymous usage metrics to Google
  (not verified).
- `REQUEST_INSTALL_PACKAGES` - lets the built-in updater install the update you confirmed.

## Build from source

Needs JDK 17, Android SDK platform 34 + build-tools 34.0.0, Gradle 8.7.

1. `scripts/fetch_model.sh` (downloads the 57 MB age model, checks sha256)
2. `echo "sdk.dir=/path/to/android-sdk" > local.properties`
3. `gradle :app:testDebugUnitTest :app:assembleRelease`
4. Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign with zipalign + apksigner
   using your own key.

## Third party

Face detection: Google ML Kit (bundled model). Age model: dima806/fairface_age_image_detection
(Apache-2.0) via onnx-community ONNX conversion, trained on FairFace (CC BY 4.0). Runtime: ONNX Runtime
(MIT). See app/src/main/assets/NOTICE.txt.
