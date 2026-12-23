#!/usr/bin/env bash
# Downloads the images listed in images.txt (SDK 34, 35 and 26) and checks them against their published SHA-512.
# After a Robolectric update, copy the new names from ~/.m2/repository/org/robolectric/android-all-instrumented.
# An image missing here is not an error: Robolectric then downloads it itself.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
path=org/robolectric/android-all-instrumented
mirrors=(
  https://repo.maven.apache.org/maven2
  https://maven-central.storage-download.googleapis.com/maven2
)

sha512() { if command -v sha512sum >/dev/null; then sha512sum "$1"; else shasum -a 512 "$1"; fi | cut -d' ' -f1; }

fetch() { # <version>
  local dir="$HOME/.m2/repository/$path/$1" name="android-all-instrumented-$1" file mirror
  mkdir -p "$dir"
  for mirror in "${mirrors[@]}"; do
    for file in "$name.pom" "$name.pom.sha512" "$name.jar" "$name.jar.sha512"; do
      curl -fsSL --retry 4 --retry-all-errors --retry-delay 5 -o "$dir/$file" "$mirror/$path/$1/$file" || continue 2
    done
    if [ "$(sha512 "$dir/$name.jar")" = "$(cut -d' ' -f1 "$dir/$name.jar.sha512")" ] &&
      [ "$(sha512 "$dir/$name.pom")" = "$(cut -d' ' -f1 "$dir/$name.pom.sha512")" ]; then
      echo "ok $1 from $mirror"
      return 0
    fi
    echo "checksum mismatch for $1 from $mirror" >&2
  done
  rm -rf "$dir"
  echo "::error::Could not download the Robolectric image $1"
  return 1
}

while read -r version; do
  [ -z "$version" ] || fetch "$version"
done <"$here/images.txt"
