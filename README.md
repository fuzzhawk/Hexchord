# Hexchord

Hex chords is a chord progression builder on a hexagonal map. This repo packages it as an Android app that runs fully offline, with no permissions.

The app is the web app in `reference/index.html` inside a WebView. `CLAUDE.md` is the plan for a native version later.

## Install it on your phone

1. Open the **Actions** tab, then the latest green **Android APK** run. You need to be signed in to GitHub.
2. Under **Artifacts**, download `hex-chords-<number>.apk`.
3. Open the file on your phone and allow your browser or file app to install apps when Android asks.

Every push builds a new APK. You can also start one with **Run workflow**. It needs Android 8.0 or later.

## Set up a signing key (do this before you save songs you care about)

Android only installs an update if it is signed with the same key as the app it replaces. Without a key of your own, each build gets a one-off key. To update, you would have to uninstall first, which deletes your songs.

On a computer with Java:

```sh
keytool -genkeypair -keystore hexchords.p12 -storetype PKCS12 -alias hexchords \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Hex chords"
base64 < hexchords.p12 | tr -d '\n'
```

In the repo's **Settings > Secrets and variables > Actions**, add two secrets:

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | The output of the `base64` command |
| `SIGNING_PASSWORD` | The password you gave `keytool` |

Keep `hexchords.p12` and its password somewhere safe, and never commit them.

To move songs between installs, or from the web version, use **Songs > Back up all** in one and **Restore a backup** in the other.

## Limits of this version

- Playback stops when you leave the app or the screen turns off.
- Sound runs through the phone's WebView, on a buffer of about 50 ms to avoid dropouts, so taps respond a little slower than in a native app.

## How it fits together

| Path | What it is |
|---|---|
| `reference/index.html` | The web app. Replace it to update the app; the build fails if the parts it patches have changed |
| `app/build.gradle.kts` | Copies the web app into the APK, with the bundled font and `android.js` added |
| `app/src/main/assets/android.js` | Swaps browser downloads, vibration and similar for Android ones |
| `app/src/main/java/.../MainActivity.kt` | The WebView, file picker, share sheet and back button |
| `app/src/androidTest` | Tests that run on an emulator in GitHub Actions |

To build locally with the Android SDK installed: `./gradlew :app:assembleRelease`.

Rubik is bundled under the SIL Open Font License, in `app/src/main/assets/fonts/OFL.txt`.
