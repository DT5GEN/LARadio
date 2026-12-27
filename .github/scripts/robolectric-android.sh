#!/usr/bin/env bash
# The Android images Robolectric runs the tests on: one refused download fails hundreds of tests at once.
# Robolectric fetches them itself in the middle of the tests, past the Gradle cache. Here they are put beforehand where it
# looks for them, with three tries each.
#
#   robolectric-android.sh key    what the cache depends on: the version of Robolectric and the Android versions in the tests
#   robolectric-android.sh fetch  downloads what is missing
set -euo pipefail
root="$(cd "$(dirname "$0")/../../android" && pwd)"
repo="${ROBOLECTRIC_REPO:-https://repo1.maven.org/maven2}"
local_repo="${ROBOLECTRIC_LOCAL:-$HOME/.m2/repository}"
pause="${ROBOLECTRIC_PAUSE:-20}"
group="org/robolectric/android-all-instrumented"

version="$(sed -n 's/^robolectric = "\(.*\)".*/\1/p' "$root/gradle/libs.versions.toml" | tr -d '\r')"
# @Config(sdk = [34]) or [30, 34]
sdks="$(grep -rhoE 'sdk = \[[0-9, ]+\]' --include='*.kt' "$root"/app/src/test "$root"/core/*/src/test | grep -oE '[0-9]+' | sort -un | tr '\n' ' ' | sed 's/ $//')"
[ -n "$version" ] && [ -n "$sdks" ] || { echo "::error::the Robolectric version or the Android versions of the tests were not found"; exit 1; }

# Which image a version of Robolectric takes (DefaultSdkProvider in its sources). A new version or a new sdk in the tests
# needs a line here; the name is in ~/.m2/repository/org/robolectric after the tests have run once. "newest" is the
# latest Android this Robolectric knows: it reads the app's resources with it, whatever sdk the tests ask for.
image() {
  case "$1:$2" in
    4.14.1:newest) echo 15-robolectric-12650502-i7 ;;
    4.14.1:34) echo 14-robolectric-10818077-i7 ;;
    4.14.1:32) echo 12.1-robolectric-8229987-i7 ;;
    *) echo "::error::add the image of Robolectric $1 for sdk $2 to .github/scripts/robolectric-android.sh" >&2; return 1 ;;
  esac
}

download() { # address, file
  local try
  for try in 1 2 3; do
    curl --fail --silent --show-error --location --connect-timeout 20 --max-time 300 -o "$2.part" "$1" && { mv "$2.part" "$2"; return 0; }
    echo "try $try failed: $1"
    [ "$try" = 3 ] || sleep "$pause"
  done
  echo "::error::the Android image for the tests was not downloaded: $1"
  return 1
}

whole() { # the file is there and matches its checksum
  [ -s "$1" ] && [ -s "$1.sha512" ] && [ "$(sha512sum < "$1" | cut -d' ' -f1)" = "$(tr -d ' \r\n' < "$1.sha512" | cut -c1-128)" ]
}

case "${1:-}" in
  key) echo "robolectric-$version-sdk-${sdks// /-}-newest" ;;
  fetch)
    for sdk in $sdks newest; do
      name="$(image "$version" "$sdk")"
      dir="$local_repo/$group/$name"
      mkdir -p "$dir"
      for ext in pom jar; do
        file="$dir/android-all-instrumented-$name.$ext"
        if whole "$file"; then echo "already here: $(basename "$file")"; continue; fi
        download "$repo/$group/$name/$(basename "$file").sha512" "$file.sha512"
        download "$repo/$group/$name/$(basename "$file")" "$file"
        whole "$file" || { rm -f "$file" "$file.sha512"; echo "::error::damaged: $(basename "$file")"; exit 1; }
        echo "downloaded: $(basename "$file")"
      done
    done ;;
  *) echo "usage: $0 key|fetch"; exit 2 ;;
esac
