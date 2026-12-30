#!/bin/sh
# usage: compcert/extract.sh <Name>
# Extract compcert/<Name>.v into compcert/out/<name>/ and javac the result
# into compcert/classes/<name>/ (log: compcert/out/<name>.javac.log).
set -eu
. "$(dirname "$0")/../scripts/env.sh"

name=$1
lower=$(echo "$name" | tr '[:upper:]' '[:lower:]')
cd "$TOP/compcert"
# CompCert's load path (-R DIR NAME ...), with DIR made absolute. It is kept
# in "$@", so that $COMPCERT may contain blanks.
INC=$(cat "$COMPCERT/_CoqProject")
# shellcheck disable=SC2086
set -- $INC
prev=
for a do
  shift
  if [ "$prev" = -R ]; then set -- "$@" "$COMPCERT/$a"; else set -- "$@" "$a"; fi
  prev=$a
done
rm -rf "out/$lower" "classes/$lower"; mkdir -p "out/$lower" "classes/$lower"

start=$(date +%s)
rocq c -q "$@" -w -all "$name.v"
echo "extraction: $(( $(date +%s) - start ))s"
wc -lc "out/$lower"/*.java

start=$(date +%s)
if javac -J-Duser.language=en -Xmaxerrs 1000 -d "classes/$lower" "out/$lower"/*.java > "out/$lower.javac.log" 2>&1; then
  echo "javac: OK ($(( $(date +%s) - start ))s)"
else
  echo "javac: FAILED, $(grep -c ': error:' "out/$lower.javac.log") errors ($(( $(date +%s) - start ))s)"
  exit 1
fi
