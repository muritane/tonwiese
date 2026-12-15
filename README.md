# Tonwiese
Your music. Nothing else.

An early offline Android music player. No ads, accounts, analytics or network permission.

## Install on your phone
1. Open the repository's Actions tab and select Android build.
2. Select a successful run (or choose Run workflow).
3. Download the tonwiese-debug artifact (GitHub login required).
4. Extract the ZIP and open app-debug.apk on your Android phone.
5. If prompted, allow installation from your file manager, then install. Disable that permission afterwards.
6. Open Tonwiese and grant music access. Copy music into your phone's Music folder if needed.

Debug builds are for testing only. GitHub runners may generate different debug signing keys, so subsequent builds may require uninstalling the old app. For durable updates use a stable private release key.

## Develop locally
Install Android Studio, JDK 17, Android SDK 35 and Gradle 8.9. Open this repository as a Gradle project, sync, and run on a connected Android device (USB debugging enabled). Alternatively run `gradle :app:assembleDebug`.

## Google Play
In Android Studio choose Build > Generate Signed Bundle / APK > Android App Bundle. Create and securely back up an upload key; never commit it. Create an app in Play Console with application ID io.github.muritane.tonwiese, enable Play App Signing, complete required declarations and upload the bundle to Internal testing. Add your Google account and open the opt-in link on your phone. Public production requires separate eligibility and review. Check current target SDK requirements before uploading; this prototype targets API 35.

## Status
Prototype: local library, playback, pause, next/previous, seeking and background media notification. No shuffle, album art or playlists yet. Device testing is required. MIT license.

## Permanent updates (recommended before first installation)
Debug builds now use a separate .debug application ID and are disposable. For your permanent app use a signed release.
1. On a computer with JDK installed run:
   ```sh
   keytool -genkeypair -v -keystore tonwiese.jks -alias tonwiese -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Keep the keystore and passwords backed up privately. Never commit them.
3. Encode the file as base64 (Linux: `base64 -w0 tonwiese.jks`; macOS: `base64 -i tonwiese.jks | tr -d '\n'`).
4. In GitHub Settings > Secrets and variables > Actions, create repository secrets TONWIESE_KEYSTORE_B64 (encoded file), TONWIESE_STORE_PASSWORD, TONWIESE_KEY_ALIAS (tonwiese), TONWIESE_KEY_PASSWORD.
5. In Actions > Android build > Run workflow, select main. After success download tonwiese-release, extract app-release.apk and install. The AAB is for Play Console.
6. For future updates repeat step 5. CI run numbers increase versionCode; the same key and app ID allow updates without uninstalling. Do not rerun an old run to produce a newer version.
7. For permanent public downloads, manually create a GitHub Release and attach the verified APK. For seamless Play updates use the same app signing certificate (not merely the upload key), or start with Play internal testing and let Play handle signing. Different signing certificates cannot normally update each other.
Only trusted main-branch code should be used for signing. Review dependency and Copilot changes before merging.
