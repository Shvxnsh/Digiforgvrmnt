# Digiforgvrmnt · Android prototype

An Android implementation of the supplied DigiLocker UI reference. **Issued → Add document** imports one PDF or up to twelve JPEG or PNG images from the system picker. Saved documents appear in Issued, Home, and Search. The viewer opens the original pages and supports zoom, paging, and Android sharing. The document's Details menu shows its source.

**Menu → Settings** lets you edit the profile and choose, replace, or remove a profile photo. My Profile can export a contact vCard.

For an Aadhaar card, enter the last four digits when importing or use **Issued → ⋮ → Edit Aadhaar number** on a saved card. Home shows a masked number. The app stores only the supplied four-digit suffix as card metadata.

Tap the profile photo in the document viewer to open the profile card with your photo, name, date of birth and gender. The card shows the Powered by DigiLocker badge. Closing it keeps the document on the same page at the same zoom.

## Run the Android build

Download the debug APK from [Android v0.5.0 Beta](https://github.com/Shvxnsh/Digiforgvrmnt/releases/tag/v0.5.0).

Use JDK 17, Gradle 8.9, Android SDK Platform 34, and Android Build Tools 34.0.0. Set `ANDROID_HOME` to the installed SDK or use Android Studio.

```sh
gradle lintDebug assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on Android 8.0 or newer. The app has its own package ID so it can coexist with the official Android installation.

## Prototype scope

- Imports live in the Android app's private, no-backup storage and are removed when the app is uninstalled. The app requests no network access. Sharing uses Android read grants for the chosen files.
- Use synthetic IDs and profile data for demonstrations. **Settings → About** identifies the build as DigiLocker Beta and explains the demonstration profile badge. The build provides no issuer verification or live DigiLocker integration.
- Home, Search, Menu, and My Profile use the supplied references. Search cards filter the documents saved in the app.

## Card artwork

- Aadhaar uses the English mark from [UIDAI's brand materials](https://uidai.gov.in/en/aadhaar-logo), reproduced in [the standalone artwork](https://commons.wikimedia.org/wiki/File:Aadhaar.svg).
- PAN uses the Income Tax Department emblem from the [DigiLocker ecosystem material](https://d1jmc0u14z2tmp.cloudfront.net/uploads/ae_circulars_office_orders/CircularsOfficeOrders-0679b2a15cd6bf8-42254841.pdf#page=7).
- The Driving License card uses the crest from the [Maharashtra Motor Vehicles Department's mParivahan presentation](https://transport.maharashtra.gov.in/Site/Upload/GR/Application%20Flow_v2.pdf#page=1).
