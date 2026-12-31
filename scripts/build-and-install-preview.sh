#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
apk_path="$project_dir/app/build/outputs/apk/debug/app-debug.apk"
build_only=false

if [[ "${1:-}" == "--build-only" ]]; then
    build_only=true
elif [[ $# -gt 0 ]]; then
    printf 'Usage: %s [--build-only]\n' "$0" >&2
    exit 2
fi

cd "$project_dir"
./gradlew :app:assembleDebug

if [[ ! -f "$apk_path" ]]; then
    printf 'Build finished without the expected APK: %s\n' "$apk_path" >&2
    exit 1
fi
printf '\nAPK: %s\n' "$apk_path"

if [[ "$build_only" == true ]]; then
    exit 0
fi

adb_bin="${ADB:-}"
if [[ -z "$adb_bin" ]]; then
    adb_bin="$(command -v adb || true)"
fi
if [[ -z "$adb_bin" ]]; then
    for candidate in "${ANDROID_SDK_ROOT:-}/platform-tools/adb" "${ANDROID_HOME:-}/platform-tools/adb" "${HOME:-}/Android/Sdk/platform-tools/adb"; do
        if [[ -n "$candidate" && -x "$candidate" ]]; then
            adb_bin="$candidate"
            break
        fi
    done
fi

if [[ -z "$adb_bin" ]]; then
    printf 'adb was not found. The APK is built; install it from Android Studio or set ADB to your adb executable.\n'
    exit 0
fi

adb_command=("$adb_bin")
if [[ -n "${ANDROID_SERIAL:-}" ]]; then
    adb_command+=( -s "$ANDROID_SERIAL" )
fi
if ! "${adb_command[@]}" get-state >/dev/null 2>&1; then
    printf 'No authorized Android device is available. The APK is built; connect and authorize the phone, then run this script again.\n'
    exit 0
fi

"${adb_command[@]}" install -r "$apk_path"
printf '\nInstalled AfterHours v0.2.4 preview. Existing app data is retained by Android when the package and signing key match.\n'
