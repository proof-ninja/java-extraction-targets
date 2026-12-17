#!/bin/sh
# Clone ZFCert at the pinned commit and compile its Rocq sources with the
# fork. Needs Stdlib (scripts/stdlib.sh). Run again when the fork was
# rebuilt and the .vo no longer load ("inconsistent assumptions").
set -eu
. "$(dirname "$0")/../scripts/env.sh"

mkdir -p "$WORK"
clone_at "$ZFCERT_URL" "$ZFCERT_COMMIT" "$ZFCERT"
cd "$ZFCERT"
# The order of ZFCert's own Makefile, which calls coqc directly.
for f in FOL ZFC ProofState TacticCompleteness NamedProofState NamedCommands \
         CertifiedSession GlobalEnvironment Audit; do
  rocq c -q -w -deprecated-from-Coq -Q coq ZFCert "coq/$f.v"
done
echo "compiled: $(find coq -name '*.vo' | wc -l) ZFCert .vo"
