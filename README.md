<p align="center">
  <img src="docs/brand/banner.png" alt="Smart TV Safety · تي في سيفتي" width="100%">
</p>

# Smart TV Safety · تي في سيفتي

<p align="center">
  <img src="docs/brand/icon.png" alt="Smart TV Safety icon" width="84">
</p>

A free, open-source Android app that turns a tablet into a TV that watches the distance. It plays a video full
screen, and when someone sits too close the screen dims in steps and finally switches off. Two modes: **children
only** (an on-device age estimate decides who counts) or **everyone**.

**[Download the latest APK](https://github.com/yasergmover-sudo/tv-safety/releases/latest)** · 106 MB ·
Android 8.0+ · front camera · landscape tablet

> **Experimental. Not tested on a device.** Nobody has run this on a physical tablet yet, so treat it as a
> prototype to try, not a finished product. It is not a safety guarantee.

## The screens

### Safe distance

The video plays full screen. A card at the bottom shows the live distance from the front camera and how much the
screen is dimmed right now: **المسافة آمنة** (distance safe) in teal, `58 cm`, `0%` dimming. The mode switch sits in
the same card, so a parent can flip between everyone and children only without leaving the video. The only other
control is **إعدادات** (settings) in the corner.

<p align="center">
  <img src="docs/screenshots/safe.png" alt="Safe distance: gauge at 58 cm, no dimming, mode switch" width="900">
</p>

### Too close: the screen dims

Cross the threshold and the card turns amber, the ring turns amber with it, and the headline changes to
**ابعد شوية عن الشاشة** (move a little away from the screen). Here the face is at `29 cm`, the overlay is at `46%`,
and the children-only mode shows what the age estimate saw: `طفل (87%)`, a child at 87% confidence.

<p align="center">
  <img src="docs/screenshots/dim.png" alt="Dimming: 29 cm, 46% overlay, child at 87%" width="900">
</p>

### Screen off

Closer still and the app covers the video with a black screen, pauses playback and shows **الشاشة اتقفلت**
(the screen is off) with the distance it wants you back at: `≈ 21 cm`. It never touches the tablet's power or
brightness settings, so the moment you move back the video returns where it stopped.

<p align="center">
  <img src="docs/screenshots/off.png" alt="Screen off view with a power icon and the distance to move back to" width="900">
</p>

### Settings

A single panel, built for a TV remote or a finger: the **sensitivity** slider (`يمين = يتقفل من بعيد أكتر`, right
means it switches off from farther away), **اختار فيديو من التابلت** to pick a local file, **فيديو تجريبي** for the
built-in demo clip, **إخفاء الأزرار** to hide the on-screen controls, and **دور على تحديث** to check GitHub
Releases. With no face in frame the gauge reads `--` and the card says **مفيش وش ظاهر** (no face visible) instead
of showing a stale number.

<p align="center">
  <img src="docs/screenshots/settings.png" alt="Settings panel: sensitivity slider, video picker, demo clip, hide buttons, check for update" width="900">
</p>

### Updates from inside the app

The app checks GitHub Releases and offers the new version in place, with the one-time Android install permission
explained before the button: **نزّل وثبّت** (download and install) or **بعدين** (later).

<p align="center">
  <img src="docs/screenshots/update.png" alt="In-app update dialog with download and install buttons" width="900">
</p>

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

**One-time migration for users of 0.4.5 and earlier:** 0.4.6 starts a new signing line. Android does not install it over a copy signed with the previous key. Uninstall the old copy, then install the signed 0.4.6 APK once and set up your preferences again. Later releases using the new key can download from inside the app and open the standard Android installer.

An in-place update needs the same signing certificate as the installed copy. If Android rejects a release because it is signed with a different key, do not uninstall until you have read that release's migration notes. Uninstalling removes the saved app settings and video selection.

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

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. The CI build artifact is unsigned; do not attach it to a public release.

### Sign and verify a release

Keep an encrypted copy of the release keystore in owner-only storage, with a second backup if possible. Keep its password separately in a password manager. Never put either into Git, release assets, or a message. Before releasing an update, compare its certificate SHA-256 to an APK downloaded from the prior release on the same signing line. A new key is not a substitute for a lost key on an existing installation.

```bash
zipalign -f 4 app/build/outputs/apk/release/app-release-unsigned.apk aligned.apk
apksigner sign --ks /secure/path/to/release.p12 --ks-key-alias tv-safety-release \
  --out SmartTVSafety-universal.apk aligned.apk
apksigner verify --print-certs SmartTVSafety-universal.apk
aapt2 dump badging SmartTVSafety-universal.apk
```

For CI signing, a repository admin sets up the `android-release` environment with deployments restricted to the default branch and owner review. Set the secrets `ANDROID_RELEASE_KEYSTORE_B64` (Base64 of the encrypted PKCS#12 file) and `ANDROID_RELEASE_KEYSTORE_PASSWORD`, and set `ANDROID_RELEASE_CERT_SHA256` to the public certificate SHA-256 without colons. Run **Sign release APK** manually from the default branch. The signing job does not run on pull requests and it produces an artifact, not a public release. GitHub cannot return stored secret values; keep a recoverable encrypted original outside GitHub.

Enter the keystore password at the prompt, not on the command line. Confirm the package remains `com.yasser.tvdim` and both version values have advanced. Attach the signed APK to a stable GitHub release and verify the `/releases/latest` result lists that asset before telling users to update.

`.github/workflows/build.yml` runs the tests and the release build on every push and uploads the unsigned APK as
a workflow artifact.

To export the optional simulated demo frames locally, run `TV_SAFETY_RENDER_DEMO=1 gradle :app:recordPaparazziDebug`. Those generated frames are not release golden fixtures.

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
