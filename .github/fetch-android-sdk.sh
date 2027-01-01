#!/usr/bin/env bash
# Downloads a part of the Android SDK, and puts it into a folder of ANDROID_HOME if its checksum is right.
# The archive has to have one folder inside. Does nothing if ANDROID_HOME already has that folder.
# For example: fetch-android-sdk.sh platform-37.2_r02.zip 17af98ec... platforms/android-37.2
set -euo pipefail
archive=$1
sha256=$2
folder=$3
SDK_URL=https://dl.google.com/android/repository

if [[ -d "$ANDROID_HOME/$folder" ]]; then exit 0; fi
new=$(mktemp -d)
curl -fsSL --retry 3 "$SDK_URL/$archive" -o "$new/archive.zip"
echo "$sha256  $new/archive.zip" | sha256sum -c -
unzip -q "$new/archive.zip" -d "$new/files"
mkdir -p "$(dirname "$ANDROID_HOME/$folder")"
mv "$new"/files/* "$ANDROID_HOME/$folder"
rm -rf "$new"
