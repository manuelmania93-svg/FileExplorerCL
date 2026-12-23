#!/usr/bin/env bash
set -euo pipefail
pkg=com.stockfileexplorer.app
apk=app/build/outputs/apk/debug/app-debug.apk
if [[ ${1:-} == --verify-upgrade ]]; then
  signer="$ANDROID_HOME/build-tools/35.0.0/apksigner"
  aapt="$ANDROID_HOME/build-tools/35.0.0/aapt"
  expected=5837c9c96e17ecd864a8664d1422c01361423cbd945950043f8fecdd03429173
  previous="$RUNNER_TEMP/sfe-previous-test.apk"
  curl -fsSL --retry 3 -o "$previous" https://github.com/manuelmania93-svg/FileExplorerCL/releases/download/v0.9.10-mehr-delete-test/File-Explorer-CL-mehr-delete-test.apk
  for target in "$previous" "$apk"; do
    cert=$("$signer" verify --print-certs "$target" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
    test "$cert" = "$expected"
    "$aapt" dump badging "$target" | sed -n '1p'
  done
  adb install "$previous"
  adb shell "run-as $pkg mkdir -p files; run-as $pkg sh -c 'echo sfe-kept > files/upgrade-marker'"
  adb install -r "$apk"
  test "$(adb shell run-as "$pkg" cat files/upgrade-marker | tr -d '\r')" = sfe-kept
  echo 'Install-over and private app data verified, no uninstall.'
fi
first_failure=0
for locale in en-US de-AT; do
  ./gradlew installDebug
  adb shell appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow
  adb shell cmd locale set-app-locales "$pkg" --locales "$locale"
  adb shell am force-stop "$pkg"
  adb shell cmd locale get-app-locales "$pkg"
  ./gradlew connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.stockfileexplorer.app.RecentFilesToolsTest \
    "-Pandroid.testInstrumentationRunnerArguments.expectedLocale=${locale%%-*}" || first_failure=1
done
adb shell cmd locale set-app-locales "$pkg" --locales ''
exit "$first_failure"
