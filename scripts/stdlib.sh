#!/bin/sh
# Build Stdlib with the fork and make it visible through ROCQPATH.
# usage: scripts/stdlib.sh [--rebuild-extraction]
#   --rebuild-extraction  only rebuild what depends on the extraction
#                         plugin (after the fork's java.ml changed)
set -eu
. "$(dirname "$0")/env.sh"

[ -x "${ROCQBIN}rocq" ] || { echo "rocq not found in $ROCQBIN: build the fork with make world" >&2; exit 1; }

if [ "${1:-}" = --rebuild-extraction ]; then
  # Corelib.extraction.Extraction's .vo changes with the plugin, which
  # breaks Stdlib's extraction/ and funind/ .vo.
  cd "$STDLIB/theories"
  rm -f extraction/*.vo funind/*.vo All.vo
  make -j"$JOBS" all >/dev/null
  exit 0
fi

mkdir -p "$WORK"
clone_at "$STDLIB_URL" "$STDLIB_COMMIT" "$STDLIB"
mkdir -p "$ROCQPATH"
ln -sfn "$STDLIB/theories" "$ROCQPATH/Stdlib"
cd "$STDLIB/theories"
make -j"$JOBS" all
