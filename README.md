<p align="center">
  <img src="docs/brand/banner.png" alt="Smart TV — شاشة تلفزيون تحمي عين طفلك" width="100%">
</p>

# Smart TV · تي في سيفتي

A free, open-source Android app that turns a tablet into a TV that watches the distance. It plays a video
full screen, and when someone sits too close the screen dims in steps and finally switches off. It can also
warn in a bundled robotic Arabic voice, then show a black danger screen if the child moves closer.

**[Download the latest APK](https://github.com/yasergmover-sudo/tv-safety/releases/latest)** · version 0.4.18 ·
Android 8.0+ · front camera · landscape tablet or phone

> **Experimental.** Device compatibility and behavior can vary. Distance and age are estimates, and the app is not a safety guarantee.

<p align="center">
  <img src="docs/brand/icon.png" alt="Smart TV icon" width="120">
</p>

## What it does

- **Distance dimming.** The front camera measures how wide the largest face is; the screen dims as it grows
  and turns off when the child is very close. Nothing else is measured.
- **Two modes.** Everyone, or children only, where an on-device age model decides who counts.
- **Spoken warnings.** Fifteen recorded Arabic lines in three stages, in a playful or a serious voice, with a
  countdown before the screen turns off and a praise line when the child backs away. Each alert group has
  its own switch.
- **Proximity warning. On by default.** The bundled robot voice asks the child to move back at a closer threshold;
  if they continue toward the screen, a black screen shows a vector eye and «خطر». Both thresholds follow the
  existing sensitivity control: the voice starts at 70% of the screen-off threshold. The alert and its voice
  start enabled; turn either off in settings. When the child crosses the voice threshold, the robot line cuts off
  any warning clip already playing, and that interrupted line does not resume. A one-time first-launch notice says
  the proximity alert is on and points to settings. Choose screen only, voice only, or both. The video audio ducks
  while a warning plays and returns afterward. A manual sound-test button is included.
- **Sound switches.** Independently control the proximity clip, calm warning, stronger warning, countdown,
  screen-off line, praise, camera-covered alert, and missing-camera-permission alert. Random clip variations
  within an event group share its switch.
- **Camera-covered alert.** If the lens is covered or the camera permission is gone, the app says so out loud
  and shows it on screen, instead of looking like it is protecting a screen it cannot see.
- **Low-light warning.** In a dark room where the camera cannot see, a small amber chip says the protection
  may not be working.
- **Updates that arrive by themselves.** Checks on open or return and every ten minutes while the app is open.
- **Sensitivity** from 0.60 to 1.60, adjusted by slider or by typing a number. The number field and slider
  stay in sync and save the same value.
- **A bar that folds away** behind a small arrow, so nobody changes the mode by accident while watching.
- **What changed in this version.** «التحديثات الجديدة» in settings shows the version installed on this device,
  its release date, and what was added, changed and fixed. The same screen opens by itself once after an
  update and never again for that version. The notes ship inside the APK, so they work offline.
- **A green dot** on the update row means a newer version exists. It clears once the update is installed or
  its download is under way.
- **A download you can watch.** Starting an update shows a progress screen with the real percentage, the
  megabytes done out of the total, and the current speed, plus a warning not to close the app or cut the
  network. A dropped connection holds the partial and resumes by itself; the transfer keeps going in a
  silent foreground service, so closing and reopening the app brings the download back where it was. The
  screen cannot be dismissed mid-transfer. At 100% the system installer opens by itself; Android still asks
  its own one confirmation question for an app installed outside the store. It ends in «التحديث تم بنجاح»,
  or a plain-Arabic failure reason with retry.
- **No restart from zero.** A download keeps the bytes it already has: a server that answers a resume request
  with the whole file is handled by skipping the part already on disk, so the bar reaches 100% without
  jumping back to the beginning. A partial is only thrown away when it is longer than the asset or its
  SHA-256 does not match.
- **Your own warning line.** Type the sentence the app says when a child gets close, in settings, and the
  app speaks it with the device's own Arabic voice: one natural sentence, no bundled audio and no voice
  styles. The default is «من فضلك ابعد عن الشاشة», and «جرّب» says the line immediately so you can hear it
  before saving. If the device has no Arabic voice, settings says so plainly and the recorded warning keeps
  playing instead, so the protection never goes silent.
- **The danger screen is its own switch.** The black screen with the eye and «خطر» can be turned off while
  the voice keeps warning, and the voice can be turned off while the screen keeps showing. The three-way
  output mode stays as it was, and neither control can silence the other. With the screen switched off the
  alert does not touch the picture at all: no black overlay, no dimming and no video stop, so the child hears
  the warning while whatever they were watching stays exactly as it is.
- **One selectable alert sound at a time.** «الإنذار الروبوت», «تحذير قريب» and «تحذير أقوى» exclude each other,
  and turning the chosen one off leaves them all off. The countdown, the screen-off line, the praise line and
  the two camera alerts keep their own switches and play alongside whichever sound is chosen.

## Checking for updates

At the top of Settings, tap **افحص التحديثات دلوقتي** beside the bell. It checks right away and shows
whether it's checking, you're up to date, an update was found, or the check failed. The app also checks
when you open it or return to it, then every ten minutes while it's in the foreground. It doesn't poll
in the background.

The update needs a higher Android `versionCode`. The app checks that the release's published signing
fingerprint matches the installed app before downloading; if it can't verify that match, it won't
download. Later checks don't restart a ready or active download. A failed download can resume the
same asset on the next check. When the download reaches 100% the installer opens by itself; Android still
asks its own confirmation for a sideloaded app, and that one tap is expected. If installs from this app are
blocked, the install action opens this app's own «install unknown apps» page — the generic list only on a
device that has no page for the app — and the install continues when you come back.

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

| Warning line | Proximity settings | Phone proximity settings |
|---|---|---|---|
| ![warning line](docs/screenshots/warning-text.png) | ![proximity warning settings](docs/screenshots/proximity-warning-settings.png) | ![phone proximity warning settings](docs/screenshots/proximity-warning-phone.png) |

| Proximity danger screen |
|---|---|---|
| ![proximity warning settings](docs/screenshots/proximity-warning-settings.png) | ![phone proximity warning settings](docs/screenshots/proximity-warning-phone.png) | ![danger screen](docs/screenshots/proximity-danger.png) |

| What's new in this version | Update download | Update finished |
|---|---|---|
| ![what's new](docs/screenshots/whats-new.png) | ![update download](docs/screenshots/update-progress.png) | ![update done](docs/screenshots/update-done.png) |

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
- Local unit tests and Paparazzi UI renders pass. The main-branch CI workflow runs an Android 8.0 (API 26)
  emulator install-and-launch check. No real TV test has been done.
- The spoken warnings, countdown, camera-covered detection, and proximity audio behavior are reasoned and unit
  tested, not verified on a physical TV.
- The device voice (TextToSpeech in Arabic) and the automatic installer opening at 100% are written against
  the Android APIs and covered by the UI and unit tests, but they need one real run on his tablet to be
  confirmed: whether that tablet has an Arabic voice installed, and the one Android confirmation tap.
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
