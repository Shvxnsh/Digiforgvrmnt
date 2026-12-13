# Digiforgvrmnt · Android prototype

An Android implementation of the supplied DigiLocker UI reference. **Issued → Add document** imports one PDF or up to twelve JPEG or PNG images from the system picker. Added documents appear in Issued, Home, and Search as manually added copies. The viewer opens the original pages and supports zoom, paging, and Android sharing.

## Run the Android build

Use JDK 17, Gradle 8.9, Android SDK Platform 34, and Android Build Tools 34.0.0. Set `ANDROID_HOME` to the installed SDK or use Android Studio.

```sh
gradle lintDebug assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on Android 8.0 or newer. The app has its own package ID so it can coexist with the official Android installation.

## Prototype scope

- Imports live in the Android app's private, no-backup storage and are removed when the app is uninstalled. The app requests no network access. Sharing uses Android read grants for the chosen files.
- Use synthetic IDs and profile data for demonstrations. The Android build identifies imports as **Added manually** and provides no issuer verification or live DigiLocker integration.
- The Home, profile, and viewer layouts follow the supplied reference. Issued, Search, and Menu use layouts informed by public references and remain open for matching against same-version captures.
