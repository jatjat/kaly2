#!/usr/bin/env bash
# Gets an archive that warm-machine.sh made, and unpacks it into a folder. If the code doesn't build or
# its tests fail, this exits with CODE_IS_BROKEN from ci.yml, so that CI doesn't try another machine
set -euo pipefail
what=$1
archive=$2
folder=$3
POLL_SECONDS=0.3
bb="$RUNNER_TEMP/bb"
state="$RUNNER_TEMP/warm-$what"
fetched="$state/fetched"

# Gets what the machine has made so far, and says if the archive is there
fetch() {
  local id
  id=$(grep -o -m1 -E 'invocation/[0-9a-f-]+' "$state/log" 2>/dev/null | head -1 | cut -d/ -f2)
  [[ -n $id ]] || return 1
  "$bb" download artifacts "$id" --output_directory="$fetched" > "$state/download-log" 2>&1 || return 1
  [[ -n $(find "$fetched" -name "$archive") ]]
}

# The archive can be there before the machine's log ends
until fetch; do
  if [[ -e $state/ended ]]; then
    if grep -q -E "The code doesn't build|Some tests failed" "$state/log"; then
      echo "::error::kaly2 doesn't build or its tests fail. The step that runs them on a warm BuildBuddy machine has the errors"
      exit "$CODE_IS_BROKEN"
    fi
    if fetch; then break; fi
    echo "::warning::BuildBuddy's warm machine has no $archive, so this machine makes it"
    cat "$state/download-log" || true
    exit 1
  fi
  sleep "$POLL_SECONDS"
done
mkdir -p "$folder"
find "$fetched" -name "$archive" -exec tar -x -C "$folder" -f {} ';'
rm -rf "$fetched"
echo "Fetched $archive after $SECONDS s"
