# CART3R CAM — clean starter project

This is a clean Android starter project for CART3R CAM.

## Current features
- CameraX rear-camera live preview
- Runtime camera permission request
- Photo capture
- Saves JPEG photos to `Pictures/CART3R-CAM`

## Build APK on GitHub (phone-friendly)
1. Upload the contents of this project to the root of your GitHub repository.
2. Open the repository's **Actions** tab.
3. Select **Build CART3R CAM APK**.
4. Tap **Run workflow** and wait for the run to finish.
5. Open the successful run and download the `CART3R-CAM-debug-apk` artifact.

The workflow uses JDK 17, Android SDK 35, and Gradle 8.9. You do not need to install Android Studio or build locally on your phone.

## Important
This is the first working camera foundation, not the full feature set yet. Color grading, LUT packs, video recording, AI framing, and advanced image processing are not implemented in this starter.
