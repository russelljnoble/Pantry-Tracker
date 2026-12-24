# Pantry Tracker

An Android app for logging what is in your pantry, fridge and freezer.

- Scan a barcode to look the product up, or add an item by hand
- Record expiry date, location, category, tags, quantity and notes
- Search and filter; the items expiring first are at the top
- Schedule repeating clean-ups, with a list of what has expired or is about to
- Daily reminder when something is close to expiring or a clean-up is due

Items are stored on the phone (and in its Android backup, if that is on). When you scan a
barcode the app has not seen before, the barcode is sent to
[Open Food Facts](https://world.openfoodfacts.org). Barcode scanning needs Google Play services.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew testDebugUnitTest assembleDebug

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. It is signed with the
debug key in this repository so that new builds install over old ones. Use a private key
before publishing the app anywhere.
