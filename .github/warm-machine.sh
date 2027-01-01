#!/usr/bin/env bash
# Runs warm-build.sh on a BuildBuddy machine, which wakes up with Bazel and its compilers still
# running. from-warm-machine.sh gets what it makes. For example: warm-machine.sh phone
set -euo pipefail
# This token signs CI in to Google, and BuildBuddy doesn't need it
unset ACTIONS_ID_TOKEN_REQUEST_TOKEN
# phone, image or tests. BuildBuddy has a machine for each of them
what=$1
# yes to also send the tools that the phone test runs with, like Java
SEND_TOOLS=${2:-no}
# When BuildBuddy saves the machine afterwards. none-available is always on master, and on a branch only if it
# finds no machine to wake up. never is the other choice
SAVE_MACHINE=${SAVE_MACHINE:-none-available}
BB_VERSION=5.0.518
BB_SHA256=3208a2d0e0ef13939f8602f53a377c8772cecfdda7dd4d344404aeae707ff522
# The same image that BuildBuddy's other machines use, see BUILD.bazel
IMAGE=docker://gcr.io/flame-public/rbe-ubuntu24-04@sha256:5f0c01e5f6d79e58d7a996330de33aa38ce599bf8431eaf27521e7602daadf50
CORES=16
MEMORY=32GB
bb="$RUNNER_TEMP/bb"
state="$RUNNER_TEMP/warm-$what"

rm -rf "$state"
mkdir -p "$state"
trap 'touch "$state/ended"' EXIT
# Two copies of this script can run at the same time, and only one of them should download bb
(
  flock 9
  if [[ ! -x $bb ]]; then
    curl -fsSL --retry 3 -o "$bb.new" \
      "https://github.com/buildbuddy-io/bazel/releases/download/$BB_VERSION/bazel-$BB_VERSION-linux-x86_64"
    echo "$BB_SHA256  $bb.new" | sha256sum -c -
    chmod +x "$bb.new"
    mv "$bb.new" "$bb"
  fi
) 9> "$bb.lock"
# Branches wake up a copy of master's machine. BuildBuddy limits how much can be saved, and after that it skips
# saving without an error
GIT_REPO_DEFAULT_BRANCH=master "$bb" remote --run_from_commit="$GITHUB_SHA" --run_from_branch="$GITHUB_REF_NAME" \
  --timeout=10m --container_image="$IMAGE" --env=SEND_TOOLS="$SEND_TOOLS" \
  --runner_exec_properties=EstimatedCPU="$CORES" --runner_exec_properties=EstimatedMemory="$MEMORY" \
  --runner_exec_properties=kaly2-makes="$what" --runner_exec_properties=snapshot-read-policy=newest \
  --remote_run_header=x-buildbuddy-platform.remote-snapshot-save-policy="$SAVE_MACHINE" \
  --script="bash .github/warm-build.sh $what" 2>&1 | tee "$state/log"
