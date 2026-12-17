#!/bin/sh
# Rebuild what depends on the fork's extraction plugin, after the fork
# was rebuilt (make world): Stdlib's extraction/ and funind/ .vo, and
# through Flocq all of CompCert's .vo.
set -eu
. "$(dirname "$0")/../scripts/env.sh"

"$TOP/scripts/stdlib.sh" --rebuild-extraction
cd "$COMPCERT"
find lib common x86 x86_64 backend cfrontend driver cparser flocq MenhirLib \
  \( -name '*.vo' -o -name '*.vos' -o -name '*.vok' \) -delete
# Upstream proofs print many deprecation warnings: keep them in a log.
log=$WORK/compcert-refresh.log
make -j"$JOBS" COQBIN="$ROCQBIN" proof >"$log" 2>&1 || { tail -20 "$log"; echo "failed, see $log" >&2; exit 1; }
echo "refreshed: $(find lib common x86 x86_64 backend cfrontend driver cparser flocq MenhirLib -name '*.vo' | wc -l) CompCert .vo"
