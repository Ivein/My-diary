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

## Release candidate tests

Manual dispatch of the Android workflow selects API 26, 31, 35, 36 and 37.0. Pushes and pull requests use API 35. Each job needs a fresh emulator. The hosted jobs run smoke tests only.

For the local suite, create a disposable API 37 emulator named DiaryRC with at least 24 GiB of data storage, set ANDROID_SERIAL to its emulator serial and install no existing diary. Start with the debug and test APKs built above. The script rejects physical phones, changes the emulator's display, font and locale, and exercises destructive restores on generated data. Recreate the AVD when done.

```sh
BENCH_RUNS=5 FIVE_GIB=true bash tools/test-rc.sh
```

Results are under app/build/rc-results. Use a clean boot for per-run logcat timings. The archive test inserts 50,000 entries in batches with 5,000 small JPEG attachments and a 100,000-character entry. The separate 5 GiB test uses synthetic SQL blobs, snapshots, restores, checks the restored payload length and reads the sentinel entry. The 3,000-page PDF + TXT test checks exact times, lists, staged images, lock handling and repeat import. The standalone TXT fixture contains 10,000 entries. None of these tests require personal exports or remote credentials.

After the suite, run `bash tools/test-rc-ui.sh` for isolated first-run checks in Russian and English and an import after locking. It clears the debug package on DiaryRC before each case. The full suite and the UI checks must not run concurrently.

For an endurance run on the dedicated DiaryRC emulator, open the Russian feed with a single synthetic diary entry titled UpgradeTest containing KeepThisEntry. Run `python3 tools/rc-soak.py` with ANDROID_SERIAL set. The script opens that entry, checks its text and navigates back every 15 minutes. It records process memory and fails on a process restart or missing UI. It does not enter PINs. A successful 24-hour run requires the final PASS line. Use `--hours 0` for one smoke cycle.

For a full run including the five benchmarks, large file and UI checks, run `python3 tools/rc-report.py --runs 5 --five-gib --ui` after both scripts. It checks the expected number of Android test results for each group. Counts include repeated runs of the same test.
