#!/bin/sh
# usage: compcert/extract.sh <Name>
# Extract compcert/<Name>.v into compcert/out/<name>/ and javac the result
# into compcert/classes/<name>/ (log: compcert/out/<name>.javac.log).
set -eu
. "$(dirname "$0")/../scripts/env.sh"

name=$1
lower=$(echo "$name" | tr '[:upper:]' '[:lower:]')
cd "$TOP/compcert"
# CompCert's load path, relative to its checkout.
INC=$(sed "s#-R \([^ ]*\)#-R $COMPCERT/\1#g" "$COMPCERT/_CoqProject")
rm -rf "out/$lower" "classes/$lower"; mkdir -p "out/$lower" "classes/$lower"

start=$(date +%s)
# shellcheck disable=SC2086
rocq c -q $INC -w -all "$name.v"
echo "extraction: $(( $(date +%s) - start ))s"
wc -lc "out/$lower"/*.java

start=$(date +%s)
if javac -J-Duser.language=en -Xmaxerrs 1000 -d "classes/$lower" "out/$lower"/*.java > "out/$lower.javac.log" 2>&1; then
  echo "javac: OK ($(( $(date +%s) - start ))s)"
else
  echo "javac: FAILED, $(grep -c ': error:' "out/$lower.javac.log") errors ($(( $(date +%s) - start ))s)"
  exit 1
fi
