# Smart TV Safety: spec

**Goal:** a tablet plays video full screen; a person getting too close to the screen triggers stepwise dimming and finally screen off.

## Behaviour
- Camera: front camera, frames analysed on device, never stored or sent.
- Face detection: Google ML Kit (bundled). Distance estimated from face size (cm, approximate).
- Age: ONNX model (FairFace ViT, int4, 57 MB). Used only in children-only mode.
- Dimming: steps by distance; off when closest threshold is crossed; restores when the person moves away.
- Modes: children only (adults do not trigger) or everyone.
- Settings: sensitivity, video source (tablet file or demo), hide buttons, update check.
- Updates: GitHub Releases check; the user taps to download and install.
- Low light: average brightness of the camera frames (Y plane). If the scene stays dark and no face is found for 4 s, a small amber chip says the protection may not be working. Clears at once on brightness or a face. Independent of the age model.

## Permissions
CAMERA, INTERNET (updates only), REQUEST_INSTALL_PACKAGES (start update install).

## Tested
- 58 JVM unit/render tests (logic, low-light guard, update parsing, UI renders).
- Age model on a 48-image set: 15/15 children flagged, 0/33 adults flagged (offline test, small set).

## Not verified
- Real-device behaviour (camera, dimming, performance, installation) has not been proven by the author.
- Accuracy in real rooms, lighting, glasses, and non-test faces.

## Limits
Estimates only. Not a safety guarantee. Arabic (Egyptian) UI only.
