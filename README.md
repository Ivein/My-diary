<p align="center"><img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="My diary"></p>
<h1 align="center">My diary</h1>
<p align="center">A private journal for Android. Write offline, mark a mood and revisit a day on the calendar.</p>
<p align="center"><a href="https://github.com/Ivein/My-diary/releases/download/v2.8.0-beta1/My-diary-2.8.0-beta1-fdroid.apk"><strong>Download APK</strong></a> &nbsp; · &nbsp; <a href="https://github.com/Ivein/My-diary/releases/tag/v2.8.0-beta1">Release notes</a> &nbsp; · &nbsp; <a href="README.ru.md">По-русски</a></p>
<p align="center"><sub>Android 8.0+ &nbsp; · &nbsp; 2.8.0-beta1 &nbsp; · &nbsp; 42 MiB &nbsp; · &nbsp; Apache-2.0</sub></p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="31%" alt="Daytime journal with mood icons and tags">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="31%" alt="Calendar of daily moods">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="31%" alt="Reading an entry at night">
</p>

<details>
<summary>More screenshots</summary>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="31%" alt="Morning by the lake">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="31%" alt="Writing habits and moods">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="31%" alt="Nighttime journal">
</p>

</details>

## A day in your diary

- **Write** a quick note or a longer story. Add photos, place stickers on the page and choose a mood.
- **Find a memory** by searching the text, tapping a tag or choosing a date. Explore your writing habits in Statistics.
- **Bring your entries along** with the import wizard for TXT and PDF exports. Review the preview before importing.

## Install or update

1. [Download the signed APK](https://github.com/Ivein/My-diary/releases/download/v2.8.0-beta1/My-diary-2.8.0-beta1-fdroid.apk) on your Android device. The source archives are for developers.
2. Open the file and select **Install** or **Update**. If Android asks, allow installation from the app that opened the file. You can turn this permission off afterwards.
3. On first launch, create a PIN or restore an encrypted backup. English and Russian follow your device language. Android 13 and later also offer a per-app language setting.

Before updating, save an encrypted backup. If Android reports a signature conflict, keep the existing app installed until you have verified your backup on another device.

## Privacy and backups

No account or Google Play services are required. Your journal stays on your device in an encrypted SQLCipher database. Save a backup to a file, share it with a cloud app through Android or send it to your own WebDAV server.

Backups use .db by default. To add a separate password to new manual and scheduled .mydiary backups, choose **Settings → Backups → Set password**.

**To restore a .mydiary file, keep both the PIN and the separate password used when you made it. Older .db files require only the original PIN.**

Argon2id derives a key from your password of at least 12 characters. XChaCha20-Poly1305 encrypts the backup and verifies its integrity. Android Keystore protects the derived key for scheduled backups. The app does not store your password.

Changing the password leaves existing files unchanged. Verify a new backup without replacing your diary before deleting an older copy. This setting does not cover sync or PDF and Markdown exports. [Format details](docs/backup-v1.md).

This developer-signed beta uses the `fdroid` flavor (`dev.mydiary.fdroid`). It is distributed through GitHub Releases and is not listed in the main F-Droid catalog. The separate `play` flavor uses a different package and storage. You can transfer data with an encrypted backup.

[Verify the download](https://github.com/Ivein/My-diary/releases/download/v2.8.0-beta1/My-diary-2.8.0-beta1-fdroid.apk.sha256) · [Report a bug](https://github.com/Ivein/My-diary/issues) · [License](LICENSE)

## Build on Linux x86_64

Install JDK 17, Android SDK platform 35, build tools 35.0.0, NDK r27d, Bash, Rust
via rustup and Cargo. Set JAVA_HOME, ANDROID_HOME and ANDROID_NDK_HOME to the
corresponding installation directories. Network access is needed to populate the
Gradle and Cargo caches on the first build.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
./gradlew :app:testFdroidDebugUnitTest :app:assembleFdroidDebug
./gradlew :app:assembleFdroidRelease
```

Gradle builds the three native modules from the locked Rust sources for all four ABIs.
The unsigned release APK is in app/build/outputs/apk/fdroid/release/.
No release signing credentials are included. Run instrumented tests only on a
disposable emulator. Tests create and replace diary data.

## Distribution

See [LICENSE](LICENSE) (Apache-2.0), [NOTICE](NOTICE), and the
[artwork inventory](ARTWORK.md) for exceptions.
Store listings are in fastlane/metadata/android.
### F-Droid packaging

Run `python3 tools/check_artwork.py` to verify the new vector resources.
The template in packaging/dev.mydiary.fdroid.yml.in is a draft for fdroiddata.
For each release, replace @REPOSITORY@ with the GitHub owner/repo
and @COMMIT@ with the full commit ID of the tag. Save the result under
metadata/dev.mydiary.fdroid.yml in fdroiddata. Check it with fdroid lint and
fdroid build --test dev.mydiary.fdroid before proposing inclusion.
The recipe strips the Play source set and both Play-only dependencies.
Local Gradle and scanner checks do not establish reproducibility on F-Droid.
