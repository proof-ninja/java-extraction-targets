#!/bin/sh
# Clone CompCert at the pinned commit, configure it and build its proofs
# (.vo) with the fork, plus the upstream ccomp (OCaml extraction) used as
# the reference in differential tests, with patches/dump-csyntax.patch
# applied so that `ccomp -interp` can dump its AST. Needs menhir (opam install menhir)
# and Stdlib (scripts/stdlib.sh).
set -eu
. "$(dirname "$0")/../scripts/env.sh"

mkdir -p "$WORK"
clone_at "$COMPCERT_URL" "$COMPCERT_COMMIT" "$COMPCERT"
cd "$COMPCERT"
# The test programs of the differential tests (CompCert-small-tests).
git submodule update --init test
# Add `-dump-csyntax FILE` to ccomp (OCaml only, no .v is touched).
patch=$TOP/compcert/patches/dump-csyntax.patch
if git apply --reverse --check "$patch" 2>/dev/null; then
  echo "dump-csyntax.patch: already applied"
else
  git apply "$patch"
fi
# configure only accepts Rocq 9.0-9.2. COQBIN is not saved in
# Makefile.config, so make needs it every time.
COQBIN=$ROCQBIN ./configure -ignore-coq-version "$COMPCERT_TARGET"
make COQBIN="$ROCQBIN" depend
make -j"$JOBS" COQBIN="$ROCQBIN" proof
# Only ccomp: `ccomp -interp` needs no runtime library (whose build fails
# on arm64 macOS for the x86_64-linux target).
make -j"$JOBS" COQBIN="$ROCQBIN" ccomp
