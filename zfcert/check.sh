#!/bin/sh
# Extract ZFCert's kernel to zfcert/out/zfcert.java, javac it, and run
# DriverZfcert on it. Passes when javac reports no error and all runtime
# checks pass. Needs zfcert/setup.sh first.
set -eu
. "$(dirname "$0")/../scripts/env.sh"

[ -f "$ZFCERT/coq/FOL.vo" ] || { echo "ZFCert is not compiled: run zfcert/setup.sh" >&2; exit 1; }

cd "$TOP/zfcert"
rm -rf out classes; mkdir -p out classes

echo "== extraction =="
rocq c -q -w -deprecated-from-Coq -Q "$ZFCERT/coq" ZFCert ExtractZfcert.v
wc -lc out/zfcert.java

echo "== javac =="
if ! javac -J-Duser.language=en -Xmaxerrs 2000 -d classes out/zfcert.java 2> out/javac.log; then
  echo "NG: $(grep -c 'error:' out/javac.log) javac errors (out/javac.log)"
  grep 'error:' out/javac.log | sed 's/^[^:]*:[0-9]*: //' | sort | uniq -c | sort -rn
  exit 1
fi
echo "OK"

echo "== runtime (DriverZfcert) =="
javac -J-Duser.language=en -d classes -cp classes DriverZfcert.java
java -cp classes DriverZfcert
