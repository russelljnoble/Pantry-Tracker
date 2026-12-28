# Pantry Tracker

## Sharing a new version

When a new version of the app is built for the user:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build the trimmed APK with `./gradlew assembleRelease`. The Google Drive connector refuses files
   over about 7 MB, and the debug APK is about 18 MB.
3. Upload it to the user's Google Drive in **My Drive > Apps > Pantry Tracker**, named
   `pantry-tracker-<version>.apk`. Leave the older versions there.

`app/google-services.json` is needed to build and is not in this public repo. Ask the user for it; never commit it.
Keep signing with `app/debug.keystore`, or updates will not install over earlier versions.
