# Pantry Tracker

An Android app for logging what is in your pantry, fridge and freezer.

**[Download the latest APK](https://github.com/russelljnoble/Pantry-Tracker/releases/latest)**
(Android 8 or later). Open it on your phone and allow installs from that source when asked.

- Scan a barcode to look the product up, or add an item by hand
- Get suggestions for things you have added before, from the third letter
- Record expiry date, location, category, tags, quantity and notes
- Search and filter; the items expiring first are at the top
- Schedule repeating clean-ups, with a list of what has expired or is about to
- Read printed expiry dates with the camera, on the phone itself (trial)
- Choose colours for light and dark mode, and a font
- Samsung One UI inspired layout, with collapsible groups
- Shopping list, shared with the household, that refills the pantry when you put things away
- Opened items get a shorter date, and fresh produce gets an estimated one
- Mark items as used or discarded, with monthly totals and what is thrown out most
- "Add food" home screen widget with its own colour, opacity and corner options
- Share one pantry with your household using a code
- Daily reminder when something is close to expiring or a clean-up is due

Items are stored on the phone (and in its Android backup, if that is on). If you create or join
a household, they are also stored in the Firebase project the app was built with. When you scan a
barcode the app has not seen before, the barcode is sent to
[Open Food Facts](https://world.openfoodfacts.org). Barcode scanning needs Google Play services.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew testDebugUnitTest assembleDebug

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. It is signed with the
debug key in this repository so that new builds install over old ones. Use a private key
before publishing the app anywhere.

## Household sharing

Sharing needs a free Firebase project. Without one the app still builds, with sharing off.

1. Create a project at <https://console.firebase.google.com>.
2. Add an Android app with the package name `app.pantrytracker`, and download
   `google-services.json` into `app/`. Git ignores this file.
3. Under Authentication, enable the Anonymous sign-in method.
4. Under Firestore Database, create a database in production mode. Its location can't be changed later.
5. Replace the contents of the database's Rules tab with `firestore.rules`, and publish.
   Do this again when that file changes: 1.7 added the history, and 1.8 the shopping list and opened items.

The rules let in anyone who knows a household's code, and nobody else. To test the rules and
syncing against local emulators (needs Node and Java 21):

    cd rules-test
    npm install
    npm test
    npx firebase emulators:exec --config ../firebase.json --project demo-pantry \
      --only firestore,auth "cd .. && ./gradlew testDebugUnitTest"

## Fonts

Bricolage Grotesque, Figtree, Nunito, Lora and Caveat, under the SIL Open Font License (see `licenses/`).
