# Changelog

## 0.4.7 (versionCode 12)
- Renamed the launcher and in-app brand to **Smart TV**. The Android application ID remains `com.yasser.tvdim`; the release workflow verifies that the signing certificate matches the published 0.4.6 APK before publishing.
- Fixed the startup safety fast-path so it is enabled only while startup artwork is visible. Permission prompts, disabled animations and restored activities no longer leave it latched.
- Added an asynchronous VideoView error fallback to the bundled demo when a selected video becomes unavailable or cannot be decoded.
- Recycled temporary camera-frame and face-crop bitmaps after on-device classification to reduce memory pressure.
- Updated release documentation, screenshots, the repository banner and GitHub Pages branding.

## 0.4.6 (versionCode 11)
- A landscape startup animation with a champagne wordmark. It is skippable and does not delay camera setup; the first reported proximity or low-light warning overrides it.
- The header and both dark fades hide together. The idle distance dock hides with them; dimming and low-light warnings bring the dock back even if it was collapsed. A screen-off warning takes over the whole view. The dock handle sits on the card edge.
- Phones keep the landscape layout.
- The three tabs that used to run across the top (settings / everyone / children only) are now one small arrow button in the corner. Tap it for a short menu with the same three choices, the active mode highlighted. The screen keeps the width they were taking.
- Mobile first: on a narrow screen the status message sits above the gauge instead of beside it, the settings buttons stack instead of running off the edge, the panel and the dock never get wider than the screen, and the settings panel covers the safe-distance bar while it is open.
- Text and numbers are a little larger (status, distance gauge, menu rows).
- The sensitivity can now be typed as an exact number in the box next to the slider. The slider and the box are the same setting: 0.60 to 1.60 in steps of 0.01, clamped to that range, saved under the same key as before, so a saved value keeps its meaning. Arabic-Indic digits and a comma decimal separator are accepted.
- The number snaps to the slider's own step (0.01), so the box and the slider can never show different values.
- New pure helpers on ProximityController (range, slider stop to value and back, parse, format) with 9 unit tests.

## 0.4.5 (versionCode 10)
- Low-light warning: when the room is dark and the camera cannot see a face, a small amber chip appears in the top corner saying the protection may not be working. Before this the app looked like it was protecting the screen while it was blind.
- Brightness is measured from the camera frames themselves (average luma of the Y plane), not from the video and not from the UI.
- It needs dark AND no face held for 4 seconds, so a single dark frame, a dark scene in the video or a blink cannot trigger it. It clears as soon as the room brightens or a face appears.
- Works in both modes and does not depend on the age model.
- New pure, unit-tested class LightWatch; 10 logic tests and 6 render/behaviour tests added (58 tests total).

## 0.4.4 (versionCode 9)
- The safe-distance bar folds away behind a small arrow: tap it once and the bar (gauge, status, mode switch) hides; tap again and it comes back. The choice is remembered, so the bar stays hidden during normal viewing and nobody can change the mode by accident.
- Detection and dimming are untouched: they keep running while the bar is hidden.
- applicationId back to `com.yasser.tvdim` so the new build updates the installed app in place (the 0.4.3 release ships under that id) instead of installing a second copy. Namespace stays `com.smarttvsafety.app`.
- Paparazzi goldens regenerated under the current package name.

## 0.4.3 (versionCode 8)
- Redesign: new "Ink Night" dark palette with mint (safe), amber (dimming), coral (off) status colours.
- Distance gauge ring (270 degrees) showing cm, inside a wide bottom status dock with the mode switch.
- New header (brand right, settings pill left), dark fades for readability over any video.
- Clearer "screen off" view: coral glow ring, large title and hint.
- Wider settings panel and larger update card.
- Docs: README with screenshots, SPEC.md, DESIGN.md, release notes.
- No change to detection, dimming logic or permissions.

## 0.4.2
- App renamed to Smart TV Safety; in-app update check via GitHub Releases; slow-device guard; signed release.

## 0.4.1 and earlier
- Prototype builds: face distance dimming, children-only/everyone modes, age model.
