# My diary

An offline personal journal for Android 8.0 and later. Write entries, attach photos,
choose a mood, decorate pages and search by tag. The interface supports English and
Russian. On Android 13 or later you can select the language in Android's app settings.

## Backups and privacy

Entries live in a local SQLCipher database. Keep your PIN safe. To restore a backup
you need the PIN that was active when it was created. A new PIN does not change older
copies. Test restoration on a separate device before deleting any data. Exported PDF
and Markdown files can contain readable private information.

The fdroid flavor (dev.mydiary.fdroid) supports files and WebDAV without Google Play
services. The separate play flavor (dev.mydiary) includes Google Drive integration.
The two packages have separate storage. Use an encrypted file to transfer data.
This repository is a beta and does not imply inclusion in any app store.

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
[artwork inventory](ARTWORK.md) for exceptions and outstanding checks.
Store listings are in fastlane/metadata/android. 
### F-Droid packaging

Run `python3 tools/check_artwork.py` to verify the new vector resources.
The template in packaging/dev.mydiary.fdroid.yml.in is a draft for fdroiddata.
Once a public release tag exists, replace @REPOSITORY@ with the GitHub owner/repo
and @COMMIT@ with the full commit ID of the tag. Save the result under
metadata/dev.mydiary.fdroid.yml in fdroiddata. Check it with fdroid lint and
fdroid build --test dev.mydiary.fdroid before proposing inclusion.
The recipe strips the Play source set and both Play-only dependencies.
Local Gradle and scanner checks do not establish reproducibility on F-Droid.
