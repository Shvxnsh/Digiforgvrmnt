# Digiforgvrmnt · Android prototype

An Android implementation of the supplied DigiLocker UI reference. **Issued → Add document** imports one PDF or up to twelve JPEG or PNG images from the system picker. Saved documents appear in Issued, Home, and Search. The viewer opens the original pages and supports zoom, paging, and Android sharing. The document's Details menu shows its source.

**Menu → Settings** lets you edit the profile and choose, replace, or remove a profile photo. My Profile can export a contact vCard.

## Run the Android build

Use JDK 17, Gradle 8.9, Android SDK Platform 34, and Android Build Tools 34.0.0. Set `ANDROID_HOME` to the installed SDK or use Android Studio.

```sh
gradle lintDebug assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on Android 8.0 or newer. The app has its own package ID so it can coexist with the official Android installation.

## Prototype scope

- Imports live in the Android app's private, no-backup storage and are removed when the app is uninstalled. The app requests no network access. Sharing uses Android read grants for the chosen files.
- Use synthetic IDs and profile data for demonstrations. **Settings → About** identifies the build as DigiLocker Beta and explains the demonstration profile badge. The build provides no issuer verification or live DigiLocker integration.
- Home, Search, Menu, and My Profile use the supplied references. Search cards filter the documents saved in the app.
