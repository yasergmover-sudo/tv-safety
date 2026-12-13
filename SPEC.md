# Smart TV: specification

**Goal:** an Android tablet plays video full-screen. A person approaching the screen triggers stepwise dimming and, at the closest configured threshold, a black in-app screen with paused playback.

## Behaviour
- Camera: front camera; frames are analysed on-device and are not stored or uploaded.
- Face detection: Google ML Kit (bundled model). Distance is estimated from face size and is approximate, not a physical measurement.
- Age: local ONNX model (FairFace-derived) used only in children-only mode.
- Dimming: follows configured proximity thresholds; the overlay increases as a face approaches and playback pauses at the closest threshold.
- Modes: children only (an approximate on-device age classifier selects the child path) or everyone.
- Settings: sensitivity, local video selection or bundled demo, hide controls, and manual update check.
- Updates: GitHub Releases metadata is checked; the user explicitly starts download and Android's package installer performs installation.
- Low light: average luma from the camera frame's Y plane. If the scene stays dark and no face is found for four seconds, a warning indicates that detection may not be working.

## Permissions
- CAMERA: local face and brightness analysis.
- INTERNET: release metadata and APK download only.
- REQUEST_INSTALL_PACKAGES: hand off a user-requested update to Android's installer.

## Automated verification
- JVM unit and Paparazzi render tests run through `:app:testDebugUnitTest`.
- Release APK assembly and Android release lint run through `:app:assembleRelease`.
- The test source currently contains 70 test methods. One demo-video test is conditional and may be skipped when its fixture is unavailable.

## Not verified
- Physical-device behaviour (camera binding, frame rate, video codecs, dimming, thermal load, installation and update) is not established by CI alone.
- Performance and classifier accuracy across real rooms, lighting, glasses, ages, skin tones and devices have not been validated as a general population claim.

## Limits
Face size is only a rough proxy for distance. Age estimation is approximate and can be biased or wrong. This app is an experimental viewing aid, not a medical device, parental-control guarantee, or substitute for supervision. Arabic (Egyptian) UI.
