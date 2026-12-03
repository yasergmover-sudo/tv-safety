# Smart TV Safety

Android app that plays a video full screen like a TV. The front camera finds faces on the device; when someone
gets close the screen dims in steps and finally turns off. Two modes: children only, or everyone.
Camera images never leave the device and are not saved. The app uses INTERNET only to check GitHub for a newer version and works fully offline otherwise; ML Kit may send anonymous usage metrics (not verified).

Prototype for a school project. Distance is an estimate from face size, age is an estimate from a model. Not a safety guarantee.

## Build (unsigned)
Needs JDK 17, Android SDK platform 34 + build-tools 34.0.0, Gradle 8.7.
1. `scripts/fetch_model.sh`  (downloads the 57 MB age model, checks sha256)
2. `echo "sdk.dir=/path/to/android-sdk" > local.properties`
3. `gradle :app:testDebugUnitTest :app:assembleRelease`
4. Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign with zipalign + apksigner using your own key.

## Third party
Face detection: Google ML Kit (bundled model). Age model: dima806/fairface_age_image_detection (Apache-2.0) via
onnx-community ONNX conversion, trained on FairFace (CC BY 4.0). Runtime: ONNX Runtime (MIT). See app/src/main/assets/NOTICE.txt.
