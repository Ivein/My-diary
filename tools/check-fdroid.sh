#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
apk=${1:-app/build/outputs/apk/fdroid/release/app-fdroid-release-unsigned.apk}
info=$(aapt dump badging "$apk" | sed -n '1p')
echo "$info"
version=$(awk '/CurrentVersion:/{print $2}' packaging/dev.mydiary.fdroid.yml.in)
code=$(awk '/CurrentVersionCode:/{print $2}' packaging/dev.mydiary.fdroid.yml.in)
[[ "$info" == *"name='dev.mydiary.fdroid' versionCode='$code' versionName='$version'"* ]]
if [[ ${GITHUB_REF_TYPE:-} == tag ]]; then
  [[ "$GITHUB_REF_NAME" == "v$version" ]]
  previous=$(git describe --tags --match 'v*' --abbrev=0 HEAD^ 2>/dev/null || true)
  if [[ -n "$previous" ]]; then
    old=$(git show "$previous:app/build.gradle.kts" | awk '/create\("fdroid"\)/{found=1} found && /versionCode =/{print $3;exit}')
    [[ "$old" =~ ^[0-9]+$ && "$code" -gt "$old" ]]
  fi
fi
for locale in ru-RU en-US; do test -s "fastlane/metadata/android/$locale/changelogs/$code.txt"; done
for abi in x86 x86_64 armeabi-v7a arm64-v8a; do
  for module in pin export recap; do
    unzip -tq "$apk" "lib/$abi/libdiary$module.so" >/dev/null
  done
done
./gradlew -q :app:dependencies --configuration fdroidReleaseRuntimeClasspath >app/build/fdroid-dependencies.txt
if grep -E 'com.google.android.gms:|com.google.firebase:| FAILED' app/build/fdroid-dependencies.txt; then exit 1; fi
if [[ $# -gt 0 ]]; then
  cert=$(apksigner verify --print-certs "$apk")
  grep -Fq 'Signer #1 certificate SHA-256 digest: ab565e86d1250e6a4beef9a97bab8862eb54511e667bba38faf712a625a3c018' <<<"$cert"
fi
(cd "$(dirname "$apk")"; file=$(basename "$apk"); sha256sum "$file" | tee "$file.sha256")
