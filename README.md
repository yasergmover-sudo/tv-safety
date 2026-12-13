<p align="center">
  <img src="docs/brand/banner.svg" alt="Smart TV · تي في سيفتي" width="100%">
</p>

# Smart TV · تي في سيفتي

<p align="center">
  <img src="docs/brand/icon.png" alt="Smart TV icon" width="84">
</p>

A free, open-source Android app that turns a tablet into a TV that watches the distance. It plays a video full
screen, and when someone sits too close the screen dims in steps and finally switches off. Two modes: **children
only** (an on-device age estimate decides who counts) or **everyone**.

**[Download the latest APK](https://github.com/yasergmover-sudo/tv-safety/releases/latest)** ·
Android 8.0+ · front camera · landscape tablet

> **Experimental. Not tested on a device.** Nobody has run this on a physical tablet yet, so treat it as a
> prototype to try, not a finished product. It is not a safety guarantee.

Every picture below is rendered from the app's own UI code by its Paparazzi tests
(`app/src/test/snapshots/images`), so the README cannot drift away from the build it documents. The example
numbers and the placeholder video background come from the test fixtures, not from a camera.

## The screens

### Safe distance

The video plays full screen. The status dock at the bottom shows the live distance from the front camera and how
much the screen is dimmed right now: **المسافة آمنة** (distance safe) in mint, `58 سم`, `تعتيم 0 بالمية`. The brand
sits in the corner, one small arrow button opens the menu, and the chevron on the dock's edge folds the whole bar
away for undisturbed viewing (it stays folded, and dimming or a warning brings it back).

<p align="center">
  <img src="docs/screenshots/safe.png" alt="Safe distance: gauge at 58 cm, no dimming" width="900">
</p>

### Too close: the screen dims

Cross the threshold and the dock turns amber, the gauge ring turns amber with it, and the message changes to
**ابعد شوية عن الشاشة** (move a little away from the screen). Here the face is at `29 سم` and the overlay is at
`تعتيم 46 بالمية`; in children-only mode the dock also shows what the age estimate saw, `طفل (87%)`.

<p align="center">
  <img src="docs/screenshots/dim.png" alt="Dimming: 29 cm, 46% overlay, child at 87%" width="900">
</p>

### Screen off

Closer still and the app covers the video with a black view, pauses playback and shows **الشاشة اتقفلت**
(the screen is off) with the distance it wants you back at: `≈ 21 سم`. It never touches the tablet's power or
brightness settings, so the moment you move back the video returns where it stopped.

<p align="center">
  <img src="docs/screenshots/off.png" alt="Screen off view with a power icon and the distance to move back to" width="900">
</p>

### One arrow instead of three tabs

The old settings / everyone / children-only tabs across the top are gone: one small arrow in the corner opens
**الإعدادات والوضع** with the same three choices, and the active mode is highlighted. The video keeps the width
the tabs were taking.

<p align="center">
  <img src="docs/screenshots/menu.png" alt="Arrow menu with Settings, Everyone and Children only" width="900">
</p>

### Settings

One panel, built for a TV remote or a finger. **الحساسية** (sensitivity) is a slider and a number box that are the
same setting: `0.60` to `1.60`, and `يمين = يتقفل من بعيد أكتر` (right means it switches off from farther away).
Then **اختار فيديو من التابلت** to pick a local file, **فيديو تجريبي** for the built-in demo clip, **إخفاء الأزرار**
to hide the on-screen controls, and **دوّر على تحديث** to check GitHub Releases.

<p align="center">
  <img src="docs/screenshots/settings.png" alt="Settings panel: sensitivity slider and number box, video picker, demo clip, hide buttons, check for update" width="900">
</p>

### Low-light warning

A dark room can blind the camera, and a blind camera looks exactly like a safe room. After four seconds of a dark
scene with no face, an amber chip says **الإضاءة ضعيفة — الحماية ممكن ماتشتغلش** (the light is low, the protection
may not be working) and the dock reads **الضوء واطي** / **مفيش وجه ظاهر** instead of a stale number. It clears the
moment the room brightens or a face appears, and it never fires on one dark frame or a dark scene in the video.

<p align="center">
  <img src="docs/screenshots/low-light.png" alt="Low-light warning chip above the dock, dock showing no face visible" width="900">
</p>

### On a phone

Phones keep the landscape layout, and the same screen fits a narrow one: the status message sits above the gauge
instead of beside it, the buttons stack instead of running off the edge, the panel covers the safe-distance bar
while it is open, and nothing is wider than the screen.

<p align="center">
  <img src="docs/screenshots/phone.png" alt="The same screen on a narrow landscape phone" width="620">
</p>

## What it does

- Full screen video from a file on the tablet, or a built-in demo clip.
- The front camera finds faces on the device and a gauge shows the estimated distance in cm.
- Too close: a dark overlay dims the video in steps. Closer still, and the app shows a full black
  "screen off" view and pauses the video. Move back and it comes back. It never touches the tablet's
  power or brightness settings.
- **Children only** or **everyone** mode, chosen from the corner menu. In children-only mode an on-device age
  model decides whether the person in front of the screen counts.
- The status dock folds away behind its own chevron and stays folded while the video plays. Dimming or a
  warning brings it back; detection never stops.
- If the camera loses the face (someone walked away, or a face is so close it fills the frame) the app
  holds the last state for 2 seconds, then eases back to normal over a few seconds.
- **Low-light warning**: in a dark room the camera may not see a face at all. When the scene stays dark and no face is found for four seconds, a small amber chip says the protection may not be working, so the screen never looks protected while it is blind.
- Sensitivity: drag the slider or type the exact number (0.60 to 1.60, steps of 0.01). Also a hide-the-controls option and a guard for slow devices.
- A landscape startup animation with the app's wordmark, skippable, that never delays camera setup: the first
  distance reading or warning cuts it short.
- Checks GitHub Releases for a newer version and installs it from inside the app.

## Install

1. Download the APK from the [latest release](https://github.com/yasergmover-sudo/tv-safety/releases/latest)
   (the asset is named `SmartTVSafety-<version>-universal.apk`).
2. Open the file. Android asks once to allow installs from this app or browser.
3. Install, open, and grant the camera permission.

**An in-place update needs the same signing certificate as the installed copy. Smart TV 0.4.7 keeps the package ID `com.yasser.tvdim` and is intended to continue the 0.4.6 signing line. Before installing or distributing it, verify that its signing certificate matches the 0.4.6 APK. Do not uninstall if Android reports a signature mismatch; uninstalling removes saved settings and the saved video selection.**

There is also a one-page Arabic site with the same download button: <https://yasergmover-sudo.github.io/tv-safety/>

## Privacy

- Camera frames are analysed in memory on the device. The app does not display a camera preview, save camera frames, or send them over the network.
- `CAMERA` is used on the device only.
- `INTERNET` is used for one thing: checking GitHub Releases for a newer version, and downloading it when you
  tap the button. Nothing else leaves the tablet.
- `REQUEST_INSTALL_PACKAGES` lets the app start the installer for an update.

## Requirements

- Android 8.0 (API 26) or newer, on arm64-v8a or armeabi-v7a.
- A front camera.
- A tablet in landscape. The layout is built for a wide screen and phones keep the same landscape layout.

## Build from source

Needs JDK 17, Android SDK platform 34 with build-tools 34.0.0, and Gradle 8.7.

```bash
scripts/fetch_model.sh                      # downloads the 57 MB age model and checks its sha256
echo "sdk.dir=/path/to/android-sdk" > local.properties
gradle :app:testDebugUnitTest :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. The CI build artifact is unsigned; do not attach it to a public release.

The screenshot fixtures are generated from the app UI with Paparazzi. They are illustrative test renders, not photos or proof of physical-device behaviour.

### Sign and verify a release

Keep an encrypted copy of the release keystore in owner-only storage, with a second backup if possible. Keep its password separately in a password manager. Never put either into Git, release assets, or a message. Before releasing an update, compare its certificate SHA-256 to an APK downloaded from the prior release on the same signing line. A new key is not a substitute for a lost key on an existing installation.

```bash
zipalign -f 4 app/build/outputs/apk/release/app-release-unsigned.apk aligned.apk
apksigner sign --ks /secure/path/to/release.p12 --ks-key-alias tv-safety-release \
  --out SmartTVSafety-universal.apk aligned.apk
apksigner verify --print-certs SmartTVSafety-universal.apk
aapt2 dump badging SmartTVSafety-universal.apk
```

For CI signing, the repository uses the protected `android-release` environment. Its deployment-branch allowlist must include the exact release branch `release/smart-tv-0.4.7`; keep the existing required owner reviewer and all other environment protections enabled. The environment stores `ANDROID_RELEASE_KEYSTORE_B64` (Base64 of the encrypted PKCS#12 file), `ANDROID_RELEASE_KEYSTORE_PASSWORD`, and the public `ANDROID_RELEASE_CERT_SHA256` fingerprint (without colons). Never print or commit the secret values. The signing workflow is dispatched from `release/smart-tv-0.4.7` with tag `v0.4.7` (or started by its one-use workflow marker commit). It checks out the exact triggering commit and asserts the checked-out SHA, signs the APK, compares its certificate against both the published 0.4.6 APK and the configured fingerprint, checks package/version/alignment, and uploads a 7-day artifact containing the signed APK, `SHA256SUMS.txt`, the public signer fingerprint, and `RELEASE-NOTES.md`. The workflow intentionally does not create the GitHub Release through `GITHUB_TOKEN`: GitHub requires `Workflows: write` when the target commit adds or changes `.github/workflows/` relative to `main`, and that permission cannot be granted to the Actions `GITHUB_TOKEN`. To avoid storing a long-lived PAT or widening automation permissions, the repository owner creates the release in GitHub's web UI after signing succeeds, using tag `v0.4.7`, target `release/smart-tv-0.4.7`, and the signed APK plus checksum file from the workflow artifact. Pull-request and ordinary build artifacts are unsigned and must never be attached as public releases. GitHub cannot return stored secret values; keep a recoverable encrypted original outside GitHub.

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
