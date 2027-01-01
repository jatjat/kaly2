#!/usr/bin/env bash
# Runs on BuildBuddy's machine, which keeps its files and its running Bazel between builds.
# warm-machine.sh starts it. What it puts in the artifacts folder, from-warm-machine.sh gets
set -euo pipefail
what=$1
BUILD_TOOLS_SHA256=01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060
PLATFORM_SHA256=17af98ec1427a1fed9ea278184aba71e53b87eca103655602f9fc64ef11ea4d3
PLATFORM_TOOLS_SHA256=214548146cadb2ca3508143d8a1d4be4c59de5bb837253e3ede89ed74cf450d1
# What Bazel exits with for these two. Anything else means that something else went wrong
BUILD_FAILED=1
TESTS_FAILED=3
export ANDROID_HOME="$HOME/android-sdk"
send="$BUILDBUDDY_ARTIFACTS_DIRECTORY"
marker="$HOME/last-build"

echo "Woken from: $(cat "$marker" 2>/dev/null || echo "nothing, this is a new machine")"

# The same versions as on GitHub's machines
.github/fetch-android-sdk.sh build-tools_r37_linux.zip "$BUILD_TOOLS_SHA256" build-tools/37.0.0
.github/fetch-android-sdk.sh platform-37.2_r02.zip "$PLATFORM_SHA256" platforms/android-37.2
.github/fetch-android-sdk.sh platform-tools_r37.0.3-linux.zip "$PLATFORM_TOOLS_SHA256" platform-tools

# What BuildBuddy already has still comes from there. Everything else compiles on this machine,
# because its compilers are already running
run_bazel() {
  local command=$1 answer=0
  shift
  # This machine's key can save results in BuildBuddy's cache, unlike the one that .bazelrc is for
  bazel "$command" --config=buildbuddy --spawn_strategy=worker,sandboxed,local --remote_upload_local_results \
    --bes_upload_mode=fully_async --execution_log_compact_file= "$@" || answer=$?
  # from-warm-machine.sh and ci.yml look for these
  if (( answer == BUILD_FAILED )); then echo "The code doesn't build"; fi
  if (( answer == TESTS_FAILED )); then echo "Some tests failed"; fi
  if (( answer != 0 )); then exit "$answer"; fi
}

send_phone_test() {
  local runfiles=bazel-bin/app/e2e/e2e.runfiles tools checksum about
  # The tools that the phone test runs with, like Java, are large and rarely change. GitHub's cache
  # usually has them, so only pack them when asked. src.zip is Java's own source code, and ct.sym
  # is only for compiling
  tools=$(mktemp)
  (cd "$runfiles" && find -L . -path ./_main -prune -o -type f ! -path ./MANIFEST ! -path ./_repo_mapping \
    ! -name src.zip ! -name ct.sym -print) | sort > "$tools"
  checksum=$(cd "$runfiles" && tr '\n' '\0' < "$tools" | xargs -0 -n 50 -P "$(nproc)" sha256sum | sort | sha256sum)
  about=$(mktemp -d)
  echo "${checksum%% *}" > "$about/tools-checksum"
  tar -ch -f "$send/own.tar" -C "$runfiles" _main _repo_mapping -C "$about" tools-checksum
  if [[ ${SEND_TOOLS:-no} == yes ]]; then tar -ch -f "$send/tools.tar" -C "$runfiles" -T "$tools"; fi
}

# The program that pushes the image, and the image without the layers of its Java base, which the
# registry already has
send_image() {
  local runfiles=bazel-bin/core/push_image_push.sh.runfiles base
  base=$(cd "$runfiles" && find -L ./*eclipse_temurin*/layout/blobs/sha256 -type f -size +1M -exec basename {} ';')
  tar -ch -f "$send/image.tar" -C "$runfiles" --exclude='./MANIFEST' --exclude='./*eclipse_temurin*' \
    --exclude='./_main/core/server_layer.tar' --exclude-from=<(sed 's|^|*/|' <<< "$base") .
}

case $what in
  phone)
    run_bazel build --remote_download_outputs=toplevel //app/e2e:e2e
    send_phone_test
    ;;
  image)
    run_bazel build --remote_download_outputs=toplevel //core:image_push
    send_image
    ;;
  tests)
    run_bazel test -- //... //app:tests //app:kaly2 -//desktop:MapViewTest
    # MapViewTest draws text, and this machine has no fonts. desktop/BUILD.bazel gives it one that does
    run_bazel test --strategy=TestRunner=remote //desktop:MapViewTest
    # This archive is empty. CI only finds it if all tests passed
    tar -c -f "$send/passed.tar" -T /dev/null
    ;;
esac
du -h "$send"/*.tar 2>/dev/null || true
echo "$(git rev-parse --short HEAD) at $(date -u +%T)" > "$marker"
