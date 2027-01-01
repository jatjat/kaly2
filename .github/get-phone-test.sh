#!/usr/bin/env bash
# Puts the phone test where wait-for-phone.sh looks for it. Our own programs come from BuildBuddy's
# warm machine. The tools that they run with, like Java, come from GitHub's cache
set -euo pipefail
# The checksum of the tools in GitHub's cache, or nothing if there are none
CACHED_TOOLS=$1
TOOLS_TIMEOUT_SECONDS=60
POLL_SECONDS=0.1
own="$RUNNER_TEMP/phone-test-own"
runfiles="$RUNNER_TEMP/phone-test.runfiles"

.github/from-warm-machine.sh phone own.tar "$own"
needed_tools=$(cat "$own/tools-checksum")
mkdir -p "$runfiles"
if [[ $needed_tools == "$CACHED_TOOLS" ]]; then
  timeout "$TOOLS_TIMEOUT_SECONDS" bash -c 'until [[ -e $1 ]]; do sleep "$2"; done' _ "$RUNNER_TEMP/tools-restored" "$POLL_SECONDS"
else
  .github/warm-machine.sh phone yes
  # This folder is in memory, so it can only be emptied
  find "$runfiles" -mindepth 1 -delete
  .github/from-warm-machine.sh phone tools.tar "$runfiles"
  echo "$needed_tools" > "$RUNNER_TEMP/new-tools"
fi
rm -rf "$runfiles/_main" "$runfiles/_repo_mapping"
cp -R "$own/_main" "$own/_repo_mapping" "$runfiles"
test -x "$runfiles/_main/app/e2e/e2e"
echo "Ready to test after $SECONDS s"
