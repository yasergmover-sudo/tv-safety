# Changelog

## 0.4.7 (versionCode 12)
- Renamed the launcher and in-app brand to **Smart TV**. The Android application ID and signing identity are unchanged.
- Fixed the startup safety fast-path so it is enabled only while startup artwork is visible. Permission prompts, disabled animations and restored activities no longer leave it latched.
- Added an asynchronous VideoView error fallback to the bundled demo when a selected video becomes unavailable or cannot be decoded.
- Recycled temporary camera-frame and face-crop bitmaps after on-device classification to reduce memory pressure.
- Updated release documentation and GitHub Pages branding.

## 0.4.6 (versionCode 11)
- Added a skippable landscape startup animation that does not delay camera setup.
- Combined the header and dark fades; the status dock hides during idle playback and returns for warnings.
- Improved narrow landscape layout, settings stacking, menu access and text sizing.
- Added editable sensitivity input synchronized with the slider (0.60–1.60, step 0.01).

## 0.4.5 (versionCode 10)
- Added a low-light warning based on camera-frame luma when no face is detected for four seconds.
- Added unit-tested light monitoring and warning behaviour.
