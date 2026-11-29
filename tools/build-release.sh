#!/usr/bin/env bash
# Build the Android, desktop and browser release files from a clean checkout.
set -euo pipefail

version=${1:?Usage: tools/build-release.sh VERSION [OUTPUT_DIRECTORY]}
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Invalid version: $version" >&2; exit 1; }
repo=$(cd "$(dirname "$0")/.." && pwd)
out=${2:-"$HOME/Projects/releases/interchange-$version"}
out=$(realpath -m "$out")
cd "$repo"

[[ -z $(git status --porcelain) ]] || { echo "The working tree has changes" >&2; exit 1; }
grep -Fq "versionName = \"$version\"" app/build.gradle.kts || { echo "The Android version differs from $version" >&2; exit 1; }
[[ -f ../Keys/interchange-keystore.properties ]] || { echo "Release signing settings are missing" >&2; exit 1; }
[[ ! -e $out ]] || { echo "Output already exists: $out" >&2; exit 1; }

gradle_home=${GRADLE_USER_HOME:-"$HOME/.gradle"}
build_root=${INTERCHANGE_BUILD_ROOT:-}
if [[ -z $build_root && -f $gradle_home/gradle.properties ]]; then
    build_root=$(sed -n 's/^interchange\.buildRoot=//p' "$gradle_home/gradle.properties" | tail -1)
fi
gradle_args=()
module_build() {
    if [[ -n $build_root ]]; then
        printf '%s/%s/%s\n' "$build_root" "${repo##*/}" "$1"
    else
        printf '%s/%s/build\n' "$repo" "$1"
    fi
}
if [[ -n $build_root ]]; then
    gradle_args+=("-Pinterchange.buildRoot=$build_root")
fi
app=$(module_build app)
desktop=$(module_build desktop)
shared=$(module_build shared)

heavy build ./gradlew "${gradle_args[@]}" :app:assembleRelease
nice -n 10 ionice -c 2 -n 7 heavy build ./gradlew "${gradle_args[@]}" \
    --no-daemon --no-parallel --max-workers=1 \
    '-Dorg.gradle.jvmargs=-Xmx7g -XX:MaxMetaspaceSize=1g -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -Dfile.encoding=UTF-8' \
    -Pkotlin.compiler.execution.strategy=in-process -Pkotlin.daemon.useFallbackStrategy=false \
    :shared:wasmJsBrowserDistribution
heavy build ./gradlew "${gradle_args[@]}" --no-configuration-cache \
    :desktop:debAmd64 :desktop:debArm64 :desktop:appImageAmd64 :desktop:appImageArm64 :desktop:windowsX64

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [[ -z $sdk && -f local.properties ]]; then
    sdk=$(sed -n 's/^sdk\.dir=//p' local.properties | tail -1)
fi
tools=$(find "${sdk:-"$HOME/Android/Sdk"}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
apk=$app/outputs/apk/release/app-release.apk
code=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
badging=$("$tools/aapt2" dump badging "$apk")
grep -Fq "versionCode='$code' versionName='$version'" <<< "$badging"
"$tools/apksigner" verify "$apk"

mkdir -p "$(dirname "$out")"
stage=$(mktemp -d "$(dirname "$out")/.interchange-$version.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
cp "$apk" "$stage/interchange-$version.apk"
cp "$desktop/deb/interchange_${version}_amd64.deb" "$desktop/deb/interchange_${version}_arm64.deb" "$stage/"
cp "$desktop/appimage/interchange-$version-x86_64.AppImage" "$desktop/appimage/interchange-$version-aarch64.AppImage" "$stage/"
cp "$desktop/windows/interchange-$version-setup.exe" "$desktop/windows/interchange-$version-windows-x64.zip" "$stage/"
web=$shared/dist/wasmJs/productionExecutable
for file in index.html loading.js load-sizes.json interchange.js synth.wasm synth-worklet.js base/manifest.json; do
    test -f "$web/$file" || { echo "Missing browser release file: $file" >&2; exit 1; }
done
music=("$web"/composeResources/com.rm.interchange.res/files/music/*.ogg)
[[ ${#music[@]} == 12 ]] || { echo "Browser release needs all twelve music tracks" >&2; exit 1; }
python3 -m zipfile -c "$stage/interchange-$version-web.zip" "$web"/*
(
    cd "$stage"
    sha256sum ./* > SHA256SUMS
    sha256sum -c SHA256SUMS
)
mv -T -- "$stage" "$out"
printf 'Release files are in %s\n' "$out"
