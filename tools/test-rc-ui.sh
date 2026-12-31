#!/usr/bin/env bash
# Runs on a disposable emulator only. Each UI case needs a fresh app.
set -euo pipefail
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ ]]
[[ $(adb emu avd name | tr -d '\r' | sed -n '1p') == DiaryRC ]]
pkg=dev.mydiary.fdroid
[[ $(adb shell run-as "$pkg" id) == *"uid="* ]]
out=app/build/rc-results
mkdir -p "$out"
failures=0
for name in firstRunTransfer englishFirstRunTransfer resumeImportAfterPickerLock; do
    adb shell pm clear "$pkg" | grep -q Success
    locale=ru
    if [[ $name == englishFirstRunTransfer ]]; then locale=en; fi
    adb shell cmd locale set-app-locales "$pkg" --user 0 --locales "$locale"
    if timeout 300 adb shell am instrument -w -e class "dev.mydiary.DiaryUiTest#$name" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/$name.log" &&
       grep -Fq 'OK (1 test)' "$out/$name.log" && ! grep -Eq 'DiaryUiTest:.*[IS]' "$out/$name.log"; then
        echo "$name passed"
    else
        failures=$((failures+1))
    fi
done
exit "$failures"
