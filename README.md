# Tonwiese
Your music. Nothing else.

An early offline Android music player. No ads, accounts, analytics or network permission. MIT licensed.

## 1. Test on your PC first (recommended)
No phone, Play Console account, GitHub Actions or signing setup is required.

1. Install [Android Studio](https://developer.android.com/studio) using the standard setup.
2. On the welcome screen choose Get from VCS / Clone Repository and enter https://github.com/muritane/tonwiese.git. Alternatively download and extract the repository ZIP and choose Open.
3. Open the project root (the folder containing settings.gradle). Let Gradle sync. Install Android SDK Platform 35 and Build Tools 35.0.0 through Tools > SDK Manager if prompted. Use JDK 17 or a compatible bundled JDK in Settings > Build, Execution, Deployment > Build Tools > Gradle. The project uses AGP 8.7.3 and Gradle 8.9; if prompted for a Gradle distribution, select a local Gradle 8.9 installation from https://gradle.org/releases/ (the repository does not yet contain a Gradle wrapper).
4. Open Tools > Device Manager > Create Virtual Device. Choose a Pixel phone and an Android 15 (API 35) system image. Download the image and finish. Enable CPU virtualization if the emulator asks.
5. Select the virtual device and the app run configuration in the toolbar. Click Run (green triangle). Android Studio builds and installs the debug app in the emulator.
6. Drag a few local MP3 files from your computer onto the emulator window. They normally appear in Downloads. In the emulator's Files app move them to Music if needed. Alternatively use the Android SDK platform-tools adb command: `adb push "song.mp3" /sdcard/Music/` and restart the emulator if the media index has not refreshed.
7. Open Tonwiese. Tap Refresh to grant music-library access and scan the device, or Add files to select local audio through the system file picker. Select a track. The emulator needs real audio files; demo tracks have been removed.

### What to test
- Play/pause, previous/next and seeking.
- Several audio files and an empty library.
- Home button and screen lock: playback and media notification.
- Reopen the app during playback.
- Airplane mode: local playback should still work.
- Deny music permission, then grant it via Android settings and refresh.

## 2. Iterate locally
Edit code in Android Studio and click Run again. The same computer's debug signing key and application ID are reused, so Android Studio normally updates the existing debug installation without uninstalling. Pull new changes using Git > Pull, then sync and run again. Commit and push only when satisfied. Debug builds have the separate ID io.github.muritane.tonwiese.debug. Keep the local debug key if you want to retain debug installations across reinstalls of your development environment.

## 3. Install on your real Android phone when ready
### Fastest: USB from Android Studio
1. On the phone open Settings > About phone and tap Build number seven times (on some devices it is under Software information).
2. Open Developer options and enable USB debugging.
3. Connect the phone with a data-capable USB cable, unlock it and accept the debugging authorization for your own PC.
4. Select the phone instead of the emulator in Android Studio and click Run.
5. Grant music access and test. Future Run operations from the same PC update the debug app in place. Disable USB debugging when finished.

### Permanent personal installation (no GitHub secrets needed)
1. In Android Studio choose Build > Generate Signed Bundle / APK > APK.
2. Select app, choose Create new keystore, save it outside the repository, and set a strong password and key alias. Keep a secure backup.
3. Select release and generate the APK. If the wizard requires a signing configuration, use the same key with the release environment variables documented below.
4. Copy the generated app-release.apk to your phone via USB or private storage, open it in Files and allow installation from that source if prompted. Disable that permission afterwards.
5. For later releases use the same key and application ID, and increase versionCode. Locally set the GITHUB_RUN_NUMBER environment variable to a larger integer before building, or update the default versionCode in app/build.gradle. Coordinate with CI version numbers if switching build methods. Android should install the new APK over the old release without removing its data.

The debug and release apps are separate. Do not expect a debug installation to turn into a release installation in place.

## 4. Optional: automated GitHub builds
Open [Actions](https://github.com/muritane/tonwiese/actions), select Android build and a successful run. Download tonwiese-debug from Artifacts (GitHub login required), extract the ZIP and open the APK on the phone. Hosted debug keys may vary; prefer local debug builds or signed releases for repeatable updates.

For signed CI releases, create a private keystore using Android Studio or keytool:
```sh
keytool -genkeypair -v -keystore tonwiese.jks -alias tonwiese -keyalg RSA -keysize 2048 -validity 10000
```
Encode it as base64 (Linux: base64 -w0 tonwiese.jks; macOS: base64 -i tonwiese.jks | tr -d '\n'). In repository Settings > Secrets and variables > Actions add TONWIESE_KEYSTORE_B64, TONWIESE_STORE_PASSWORD, TONWIESE_KEY_ALIAS and TONWIESE_KEY_PASSWORD. Run Android build manually on main, then download tonwiese-release. For local Gradle signing use TONWIESE_KEYSTORE (absolute file path) and the same three password/alias environment variables. Never commit keys or passwords. CI run numbers increase versionCode; do not rerun an older run to make a newer release. Review all changes before signing. Attach a verified APK to a GitHub Release for permanent downloads if desired.

## 5. Optional: Google Play
Only after you are satisfied with the app, create a Play Console account and app with ID io.github.muritane.tonwiese. Generate a signed Android App Bundle (AAB), enable Play App Signing, complete declarations and upload to Internal testing. Add your Google account and open the opt-in link. Public production requires separate eligibility and review. Check current target SDK requirements (this prototype targets API 35). If moving from a locally signed release to Play, ensure the Play app signing certificate matches the local release certificate, not just the upload certificate; otherwise a one-time reinstall may be necessary.

## Library, playlist and sleep timer
- All songs combines the scanned device library with manually selected local audio. Refresh deduplicates matching MediaStore identities and canonical paths without deleting any music. Different files with identical titles remain separate; some document providers may not expose enough identity information to detect every duplicate.
- Open Playlists > New playlist, enter a name, then Add songs. Search, sort and select tracks; tap Add selected. You can also select tracks in All songs and choose an existing or new playlist. Open a playlist to play it; long-press its name to rename or delete it. Remove songs inside a playlist without deleting music files. The old single playlist is migrated to My playlist.
- Sort by name, artist, album, duration, date added/modified or folder, ascending or descending. Unknown metadata may be unavailable for imported files.
- Tap Sleep to choose Off, 10, 15, 30 or custom 1–1440 minutes. With Play until current song ends selected, the track playing when the timer expires is allowed to finish; otherwise playback pauses at expiry. Timer lives in the playback service and is cleared when the service ends. The timer uses elapsed real time and a local playback wake lock; no Internet access is needed.
- The player card shows the current title, artist and playback state. Its matching library row is labeled Current track.
- Tonwiese remembers the last library view and sort, shuffle and repeat, and your sleep timer choices. After restarting the app's process, the last available track and seek position are restored paused. Tap Play to continue. A running sleep countdown is never restarted from saved state.
- Old generated demo files are removed from app-private storage on upgrade; actual music is never deleted.

### Regression checklist
1. Import an already scanned song, refresh twice and confirm one row remains. Import two different files with the same title and confirm both remain.
2. Select multiple songs across search/sort changes, add them, open Playlist and play; restart app and confirm membership persists. Long-press to remove a song, verify it remains in All songs.
3. Set a custom one-minute timer during a long song, lock the screen and verify playback pauses at expiry. Repeat with finish-current-song checked and verify playback stops at the song boundary even with repeat/shuffle on. Cancel with Off and verify playback continues.
4. Check sorting, music permission denied, unavailable imported files and background playback.
5. Play the second song in a playlist, seek, toggle shuffle and repeat, and choose a sleep preset. Pause, force-stop Tonwiese and reopen. Check that the playlist, settings, title, and position are restored without audio or an active countdown. Tap Play to resume. Remove the saved file and confirm the app does not substitute a different song on launch.
6. While a track is playing, use Next or let it end. The card and highlighted row should follow it. Pause and filter the song out: the card should still identify the current track and say Paused.

- Tap the system media notification or media card (not its playback buttons) to reopen Tonwiese while playing.
- Regression: create two playlists, add overlapping songs, rename/delete one, restart and verify the other remains. Start playback, pull down the notification shade and tap the media card to return to the app.

## Status
Local library, file import, search/sort, multiple named playlists, sleep timer, playback controls, shuffle/repeat and background notification. Album artwork is not implemented. Build and device testing are required.
