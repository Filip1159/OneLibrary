# OneLibrary

An Android app for two public libraries in Lower Silesia: the **Wrocław** city library and the **Trzebnica** library. It shows your loans from both in one place, renews them, searches both catalogues at once, and reminds you when a book is almost due.

<p align="center">
  <img src="docs/screenshots/loans.png" width="240" alt="My loans: one tab per library">
  <img src="docs/screenshots/search.png" width="240" alt="Searching for Nesbø, filtered to Trzebnica, with book covers">
  <img src="docs/screenshots/availability.png" width="240" alt="Królestwo by Jo Nesbø: cover, availability and today's opening hours">
</p>

## Features

### My loans
- One tab per library, with **Borrowed now** and **History** lists.
- Renew a loan from the list, when the library allows it. The app asks you to confirm first.
- The app logs in by itself using the saved login. In Wrocław you can also sign in once on the library's own web page instead, without saving anything.

### Search both libraries
- One query searches both catalogues; you don't need to log in.
- Filter chips (**Both** / **Wrocław** / **Trzebnica**) show how many results each library has.
- Each result shows its author, year, format (book, audiobook…) and how many branches have a copy.
- Book covers: Trzebnica's come from its own catalogue. Wrocław's catalogue has none, so the app looks them up by ISBN on Google Books and Open Library. That finds roughly half of them; the rest show a placeholder.
- Open a result to see which branches have it on the shelf, **whether each one is open today**, and a map link for each branch.

<p align="center">
  <img src="docs/screenshots/saved-logins.png" width="240" alt="Saved logins page">
  <img src="docs/screenshots/dark.png" width="240" alt="Search results in the dark theme">
</p>

### Saved logins
- You enter each library's login and password once.
- The page is locked behind your fingerprint, face or screen lock. It locks again whenever you leave the app, and it is hidden from screenshots and the recent-apps view.
- The password is encrypted (AES-GCM) with a key that stays in the Android Keystore. App data is excluded from backups.

### Due-date reminders
- Every day around 9:00 the app checks both libraries in the background (WorkManager).
- If any book is due within a week, or is already overdue, it sends one notification that lists them all.

### Themes
- System, light or dark theme, plus optional colors taken from your wallpaper (Material You).

## Building

Requirements: Android Studio with Android SDK 37. The app runs on Android 10 (API 29) or newer.

```sh
./gradlew :app:assembleDebug        # build
./gradlew :app:installDebug         # install on a connected device / emulator
./gradlew :app:testDebugUnitTest    # JVM unit tests (parsers, hours, due-date logic)
./gradlew :app:connectedDebugAndroidTest  # device tests (Keystore-encrypted logins, settings)
```

Gradle runs on JDK 25. The device tests clear the app's saved logins and settings on the device they run on, so use an emulator. If more than one device is connected, choose one with `ANDROID_SERIAL=emulator-5554`.

GitHub Actions (`.github/workflows/ci.yml`) runs on every push to `master` and on every pull request. One job runs the unit tests and lint and builds the debug APK. The other runs the device tests on an API 34 emulator. Test reports and the APK are uploaded as build artifacts.

The Saved logins page needs a screen lock. On an emulator, set a PIN in *Settings → Security* first.

### Testing reminders

Debug builds include a broadcast receiver that runs the due-date check right away. You can pass a different date to check against:

```sh
adb shell am broadcast -a com.fwisn.onelibrary.CHECK_DUE_DATES -p com.fwisn.onelibrary --es today 2027-01-08
```

## Project layout

```
app/src/main/java/com/fwisn/onelibrary/
├── MainActivity.kt          bottom navigation: My loans / Search / Saved logins
├── LibraryViewModel.kt      app state for all screens
├── DueReminders.kt          daily background check and notification
├── data/
│   ├── PrimoClient.kt       Wrocław (Primo catalogue and account)
│   ├── MakClient.kt         Trzebnica (MAK / szukamksiazki.pl)
│   ├── BranchHours.kt       opening hours scraped from the libraries' websites
│   ├── LibraryMaps.kt       map links for the branches
│   ├── Covers.kt            cover lookup by ISBN (Google Books, Open Library)
│   ├── SessionStore.kt      tokens and Keystore-encrypted passwords
│   └── DueSoon.kt           picks loans due soon and writes the notification text
└── ui/                      Jetpack Compose screens (Material 3)
```

Built with Kotlin, Jetpack Compose (Material 3), WorkManager, jsoup and Coil.
