#!/usr/bin/env bash
# Only use a disposable AVD. The instrumented suite creates and deletes its own diary.
set -euo pipefail
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ ]]
[[ "$1" == DiaryCI || "$1" == MyDiaryQA ]]
[[ $(adb emu avd name | tr -d '\r' | sed -n '1p') == "$1" ]]
adb install -R app/build/outputs/apk/fdroid/debug/app-fdroid-debug.apk
adb install -t -R app/build/outputs/apk/androidTest/fdroid/debug/app-fdroid-debug-androidTest.apk
if (( $(adb shell getprop ro.build.version.sdk | tr -d '\r') >= 33 )); then
    adb shell cmd locale set-app-locales dev.mydiary.fdroid --user 0 --locales ru
fi
tests=(backupHistoryRoundTrip reviewBeforeReplacingDiary interruptedInstallReturnsToOriginal portableProtectedBackup shareEncryptedBackupWithoutDriveLogin cancelledRestoreKeepsDiaryOpen insufficientSpaceKeepsDiaryOpen backupRestoresUnderItsOwnPinReplacingAnotherDiary webDavBackupRoundTrip)
if [[ ${LARGE_BACKUP:-false} == true ]]; then tests+=(largeProtectedSqlCipherFile); fi
printf -v suite 'dev.mydiary.EncryptedDiaryTest#%s,' "${tests[@]}"
adb shell am instrument -w -e largeBackup "${LARGE_BACKUP:-false}" -e class "${suite}dev.mydiary.BackupUiTest" dev.mydiary.fdroid.test/androidx.test.runner.AndroidJUnitRunner | tee app/build/backup-tests.log
grep -Fq "OK ($((${#tests[@]} + 2)) tests)" app/build/backup-tests.log
