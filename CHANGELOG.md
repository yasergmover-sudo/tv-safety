# Changelog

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
