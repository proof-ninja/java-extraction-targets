# Common settings, sourced by the other scripts. Every path can be
# overridden from the environment, e.g. to reuse existing checkouts:
#   ROCQ=~/src/rocq COMPCERT=~/src/CompCert compcert/extract.sh Cexec1

TOP=$(cd "$(dirname "$0")/.." && pwd)
. "$TOP/scripts/versions.sh"

# The proof-ninja/rocq fork (branch java_extraction), built with
# `make world` (dev mode; `dune build -p` changes Corelib's digests).
: "${ROCQ:=$TOP/../rocq}"
: "${ROCQBIN:=$ROCQ/_build/install/default/bin/}"

# Upstream checkouts.
: "${WORK:=$TOP/_work}"
: "${STDLIB:=$WORK/stdlib}"
: "${COMPCERT:=$WORK/CompCert}"
: "${ZFCERT:=$WORK/zfcert}"

: "${JOBS:=$(nproc 2>/dev/null || echo 4)}"

# Stdlib is not installed: it is found through ROCQPATH.
ROCQPATH=$WORK/rocq-path
export ROCQPATH
PATH=$ROCQBIN:$PATH
export PATH

# clone_at URL COMMIT DIR: clone DIR unless it exists, then check out COMMIT.
clone_at() {
  if [ ! -d "$3/.git" ]; then
    git clone "$1" "$3"
  fi
  git -C "$3" fetch -q origin "$2" 2>/dev/null || true
  git -C "$3" checkout -q "$2"
}
