#!/usr/bin/env bash
# Runs the phone test once the phone is ready
set -euo pipefail
temp=$1
shift
PHONE_TIMEOUT_SECONDS=360
TEST_TIMEOUT_SECONDS=900
POLL_SECONDS=0.2

# Bazel's --run_under passes the test's command. Without one, run what get-phone-test.sh prepared,
# in the same folders and with fresh storage, like Bazel does
if (( ! $# )); then
  runfiles="$temp/phone-test.runfiles"
  export TEST_SRCDIR="$runfiles" RUNFILES_DIR="$runfiles" JAVA_RUNFILES="$runfiles"
  export TEST_WORKSPACE=_main TEST_TMPDIR="$temp/phone-test-tmp"
  mkdir -p "$TEST_TMPDIR"
  cd "$runfiles/_main"
  set -- timeout "$TEST_TIMEOUT_SECONDS" "$runfiles/_main/app/e2e/e2e"
fi

until [[ -f "$temp/phone-ready" ]]; do
  if (( SECONDS >= PHONE_TIMEOUT_SECONDS )); then
    echo "Timed out waiting for the emulator" >&2
    exit 1
  fi
  sleep "$POLL_SECONDS"
done
"$@"
