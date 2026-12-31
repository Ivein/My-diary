#!/usr/bin/env bash
# Run only on an empty disposable AVD. These tests replace their own app data.
set -euo pipefail
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ ]]
[[ $(adb emu avd name | tr -d '\r' | sed -n '1p') == DiaryRC ]]
[[ $(adb shell getprop sys.boot_completed | tr -d '\r') == 1 ]]
pkg=dev.mydiary.fdroid
out=app/build/rc-results
mkdir -p "$out"
# Do not reuse successful logs from an earlier, interrupted run.
if [[ -n "$(ls -A "$out")" ]]; then
    previous=$(mktemp -d app/build/rc-previous-XXXXXXXX)
    mv "$out" "$previous/rc-results"
    mkdir -p "$out"
fi
adb install -R app/build/outputs/apk/fdroid/debug/app-fdroid-debug.apk
adb install -t -R app/build/outputs/apk/androidTest/fdroid/debug/app-fdroid-debug-androidTest.apk
adb shell cmd locale set-app-locales "$pkg" --user 0 --locales ru
failures=0
run_suite() {
    local label=$1 expected=$2 classes=$3
    shift 3
    echo "Starting $label"
    if timeout 2400 adb shell am instrument -w -e rcLoad true -e largeBackup true "$@" -e class "$classes" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/$label.log" &&
        grep -Eq "^OK \($expected tests?\)" "$out/$label.log"; then
        echo "$label passed"
    else
        failures=$((failures+1))
        adb shell am force-stop "$pkg"
    fi
}
diary=dev.mydiary.EncryptedDiaryTest
run_suite core 7 dev.mydiary.BackupUiTest,dev.mydiary.PinCompatibilityTest,dev.mydiary.TagsMigrationTest,dev.mydiary.WebDavTest
# Exclude only the two tests requiring private external fixtures. Large loads run separately.
cases=(cancelledRestoreKeepsDiaryOpen insufficientSpaceKeepsDiaryOpen portablePhotoAndDraft importTimeSurvivesRestart patternAndLockout pdfPhotosRoundTrip interruptedInstallReturnsToOriginal missingBackupKeyRequiresPin backupProgressAndCancellation backupHistoryRoundTrip reviewBeforeReplacingDiary portableProtectedBackup shareEncryptedBackupWithoutDriveLogin largeDiaryFeed encryptedCrudFtsDraftAndPortableRestore backupRestoresUnderItsOwnPinReplacingAnotherDiary nativeYearAndCombinedSearch separateBooksAndSealedMedia photoAndChecklistRoundTrip mediaSurvivesHistoryAndSnapshot historyVerificationAndLimits webDavBackupRoundTrip twoPhones localInsightsScope)
printf -v suite "$diary#%s," "${cases[@]}"
run_suite regression "${#cases[@]}" "${suite%,}"
for name in rcTenRestores rcArchive rcTextImport largeImportWithLockAndStagedPhotos multiYearExportAfterLock; do
    run_suite "$name" 1 "$diary#$name"
done
for i in $(seq 1 "${BENCH_RUNS:-1}"); do
    run_suite "backup-$i" 1 "$diary#largeProtectedSqlCipherFile"
done
if [[ ${FIVE_GIB:-false} == true ]]; then
    run_suite fiveGiB 1 "$diary#largeProtectedSqlCipherFile" -e fiveGiB true
fi
adb logcat -d -s DiaryLoad:I Diary22:I > "$out/timings.log"
run_suite theme 1 dev.mydiary.DarkThemeTest#manualSceneOverridesPhoneTheme
for mode in compact tablet; do
    if [[ $mode == compact ]]; then
        adb shell wm size 672x1344
        adb shell wm density 336
        adb shell settings put system font_scale 2.0
    else
        adb shell wm size 1600x1200
        adb shell wm density 240
        adb shell settings put system font_scale 1.0
    fi
    if [[ $mode == tablet ]]; then adb shell cmd locale set-app-locales "$pkg" --user 0 --locales en; fi
    sleep 2
    run_suite "$mode" 2 dev.mydiary.BackupUiTest
done
adb shell cmd locale set-app-locales "$pkg" --user 0 --locales ru
adb shell wm density reset
adb shell wm size reset
adb shell settings delete system font_scale
echo "Failed suites: $failures"
exit "$failures"
