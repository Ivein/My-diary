# Android checks

The Android F-Droid workflow runs on pull requests, pushes to main, version tags and manual dispatch. It uses an ephemeral API 35 emulator, JDK 17, Android SDK 35 and NDK r27d. No signing key or publishing credentials are required. The release APK in the CI artifact is unsigned.

After installing the toolchains described in README.md, run from the project root:

```sh
for module in pin recap export; do
  cargo test --locked --manifest-path "native/$module/Cargo.toml" || exit 1
done
./gradlew :app:assembleFdroidDebug :app:assembleFdroidDebugAndroidTest :app:testFdroidDebugUnitTest :app:lintFdroidDebug :app:assembleFdroidRelease
bash tools/check-fdroid.sh
```

Use an empty disposable emulator named DiaryCI or MyDiaryQA. Set ANDROID_SERIAL to its emulator serial and put adb on PATH. The runner refuses existing installations. It writes test data, deletes the test diary and leaves the debug packages installed. Recreate the disposable emulator before rerunning.

```sh
bash tools/test-backups.sh DiaryCI
```

Set LARGE_BACKUP=true for the 520 MiB Android test. The optional host test needs at least 5.1 GiB of free space:

```sh
cargo test --locked --release --manifest-path native/pin/Cargo.toml multi_gib_roundtrip -- --ignored
```

For a manually signed GitHub release, run `bash tools/check-fdroid.sh path/to/signed.apk` from the matching checkout. This checks the developer certificate used for GitHub builds. F-Droid repository signing is separate. The script checks the application ID, version metadata, native libraries, runtime dependency report and changelogs, then writes a SHA-256 sidecar. For version tag builds it checks the tag and compares the F-Droid code against the previous version tag.
