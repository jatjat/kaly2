#!/usr/bin/env bash
# Starts the phone that the Android app is tested on, and keeps it on until the test is done. The first
# time, it sets the phone up and saves it, so that CI can put the saved phone into GitHub's cache
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$PATH"
# To update these, pick a stable version from https://dl.google.com/android/repository/repository2-3.xml
# and from sys-img2-3.xml in its folders sys-img/aosp_atd and sys-img/android
EMULATOR_ZIP=emulator-linux_x64-16970787.zip
EMULATOR_SHA256=a4405349d8a9c52136ab7861e5331dc40e85574bd91cb8889a298a2ff4c52e26
# A small Android image that Google makes for automated tests
SMALL_IMAGE=aosp_atd
SMALL_IMAGE_ZIP=sys-img/aosp_atd/x86_64-36_r01.zip
SMALL_IMAGE_SHA256=6fa5785398b19c0b55efdc154f17f9f0e4fa07330bbf2052e21baeb881e7697d
FULL_IMAGE=default
FULL_IMAGE_ZIP=sys-img/android/x86_64-36_r02.zip
FULL_IMAGE_SHA256=e1b9d9fb665001ef27b16e57d8762a2d54aec6bff617e17506edb8676667b9da
IMAGES=system-images/android-36
PORT=5554
FULL_PHONE_PORT=5556
CORES=4
MEMORY_MB=1536
DATA_PARTITION_SIZE=2G
# Half of a Pixel 7's width, height and density, so that everything on the screen has the same layout
SCREEN_WIDTH=540
SCREEN_HEIGHT=1200
SCREEN_DENSITY=210
BOOT_TIMEOUT_SECONDS=300
TEST_TIMEOUT_SECONDS=600
POLL_SECONDS=0.1
MENU_KEY=82
# Otherwise the emulator only compresses a saved phone if the computer has little memory free
export ANDROID_SNAPSHOT_COMPRESS=1
export ANDROID_AVD_HOME="$HOME/.android/avd"

if [[ ${PHONE_CACHED:-} != true ]]; then
  # GitHub's machines can come with another version
  rm -rf "$ANDROID_HOME/emulator"
  .github/fetch-android-sdk.sh "$EMULATOR_ZIP" "$EMULATOR_SHA256" emulator
  .github/fetch-android-sdk.sh "$SMALL_IMAGE_ZIP" "$SMALL_IMAGE_SHA256" "$IMAGES/$SMALL_IMAGE/x86_64"
  # Leaves out what a phone without a window doesn't use: the window's toolkit, the other engines, and
  # the other graphics drivers. SwiftShader stays, because the phone's Vulkan comes from it
  engines="$ANDROID_HOME/emulator/qemu/linux-x86_64"
  graphics="$ANDROID_HOME/emulator/lib64"
  rm -rf "$graphics/qt" "$graphics/gles_mesa" "$graphics/vulkan/layers" "$graphics"/vulkan/libvulkan_lvp* \
    "$engines"/qemu-system-aarch64* "$engines"/qemu-system-armel* "$engines"/qemu-system-i386* \
    "$engines/qemu-system-x86_64"
fi

# Writes the settings of a phone with one of the Android images
make_phone() {
  local name=$1 image=$2
  mkdir -p "$ANDROID_AVD_HOME/$name.avd"
  cat > "$ANDROID_AVD_HOME/$name.ini" <<EOF
avd.ini.encoding=UTF-8
path=$ANDROID_AVD_HOME/$name.avd
target=android-36
EOF
  cat > "$ANDROID_AVD_HOME/$name.avd/config.ini" <<EOF
avd.ini.encoding=UTF-8
abi.type=x86_64
disk.dataPartition.size=$DATA_PARTITION_SIZE
hw.cpu.arch=x86_64
hw.device.manufacturer=Google
hw.device.name=pixel_7
hw.keyboard=no
hw.lcd.density=$SCREEN_DENSITY
hw.lcd.height=$SCREEN_HEIGHT
hw.lcd.width=$SCREEN_WIDTH
hw.mainKeys=no
image.sysdir.1=$IMAGES/$image/x86_64/
tag.id=$image
EOF
}
if [[ ! -f "$ANDROID_AVD_HOME/test.ini" ]]; then make_phone test "$SMALL_IMAGE"; fi

# Starts a phone on a port, then waits until it has booted
boot() {
  local port=$1
  shift
  # Without -lowram the emulator raises the memory to its own minimum. -logcat stops the
  # phone copying every log line to this computer. adb logcat still reads them
  "$ANDROID_HOME/emulator/emulator" -port "$port" -cores "$CORES" -memory "$MEMORY_MB" -lowram -logcat '*:S' \
    -camera-back none -no-window -gpu swangle -no-metrics -noaudio -no-boot-anim "$@" &
  pid=$!
  trap 'kill "$pid" 2>/dev/null || true' EXIT
  timeout "$BOOT_TIMEOUT_SECONDS" bash -c '
    until [[ $(adb -s "$1" shell getprop sys.boot_completed 2>/dev/null) == 1 ]]; do
      kill -0 "$2" || exit 1
      sleep "$3"
    done
  ' _ "emulator-$port" "$pid" "$POLL_SECONDS"
}

# Android's Settings app asks for the PIN when the phone pairs with the robot. The small image doesn't
# have that app, so this copies it off a phone with the full image
settings_apk="$ANDROID_HOME/$IMAGES/$SMALL_IMAGE/Settings.apk"
if [[ ! -d "$ANDROID_AVD_HOME/test.avd/snapshots/clean" && ! -f $settings_apk ]]; then
  .github/fetch-android-sdk.sh "$FULL_IMAGE_ZIP" "$FULL_IMAGE_SHA256" "$IMAGES/$FULL_IMAGE/x86_64"
  make_phone full "$FULL_IMAGE"
  boot "$FULL_PHONE_PORT" -avd full -no-snapshot
  apk_path=$(adb -s "emulator-$FULL_PHONE_PORT" shell pm path com.android.settings)
  adb -s "emulator-$FULL_PHONE_PORT" pull "${apk_path#package:}" "$settings_apk"
  adb -s "emulator-$FULL_PHONE_PORT" emu kill
  wait "$pid"
  # The phone with the full image isn't needed again, and shouldn't end up in GitHub's cache
  rm -rf "$ANDROID_AVD_HOME/full.avd" "$ANDROID_AVD_HOME/full.ini" "$ANDROID_HOME/$IMAGES/$FULL_IMAGE"
fi

phone=("$PORT" -avd test -snapshot clean -no-snapshot-save -packet-streamer-endpoint default)
on_phone() { adb -s "emulator-$PORT" "$@"; }
clean_disks="$RUNNER_TEMP/clean-disks"
# netsimd connects the phone's Bluetooth to the pretend robot. The emulator uses the one that's already on
if [[ -d "$ANDROID_AVD_HOME/test.avd/snapshots/clean" ]]; then
  "$ANDROID_HOME/emulator/netsimd" &
fi
boot "${phone[@]}"
# Saves the phone before our app is installed and before it's paired with the robot
if ! on_phone emu avd snapshot list | grep -q clean; then
  on_phone install -r -d "$settings_apk"
  on_phone emu avd snapshot save clean
  # The app will draw with Vulkan, so this fails if the phone doesn't offer it
  on_phone shell pm list features | grep vulkan
  # Tests on the saved phone, like every later run does. The test writes to the phone's disks, so this
  # keeps clean copies for the cache
  on_phone emu kill
  wait "$pid"
  mkdir -p "$clean_disks"
  cp "$ANDROID_AVD_HOME"/test.avd/*.qcow2 "$clean_disks"
  boot "${phone[@]}" -force-snapshot-load
fi
# A phone that wakes up from a snapshot only finds netsimd after its Bluetooth is switched off and on
on_phone shell svc bluetooth disable
on_phone shell svc bluetooth enable
on_phone shell input keyevent "$MENU_KEY"
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  on_phone shell settings put global "$setting" 0.0
done

# wait-for-phone.sh starts the test when this file is there. The phone stays on until the test is done
touch "$RUNNER_TEMP/phone-ready"
timeout "$TEST_TIMEOUT_SECONDS" bash -c 'until [[ -e "$RUNNER_TEMP/tests-ran" ]]; do sleep "$1"; done' _ "$POLL_SECONDS"

if [[ -d $clean_disks ]]; then
  on_phone emu kill
  wait "$pid"
  mv "$clean_disks"/*.qcow2 "$ANDROID_AVD_HOME/test.avd"
else
  # Nothing on this phone is kept, so it doesn't have to shut down properly
  kill -KILL "$pid"
  pkill -KILL netsimd || true
fi
