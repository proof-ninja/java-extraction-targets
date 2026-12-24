#!/bin/sh
# Generate reduced versions of CompCert's test/c programs, small enough for
# the reference interpreter. Only the problem-size constants are changed.
#   make-small-c.sh SRC_DIR OUT_DIR
set -eu
SRC=$1
OUT=$2
mkdir -p "$OUT"
red() {  # red NAME PERL-SUBSTITUTION...
  n=$1; shift
  cp "$SRC/$n.c" "$OUT/$n.c"
  for s in "$@"; do
    before=$(cksum < "$OUT/$n.c")
    perl -pi -e "$s" "$OUT/$n.c"
    if [ "$before" = "$(cksum < "$OUT/$n.c")" ]; then
      echo "make-small-c: '$s' changed nothing in $n.c" >&2; exit 1
    fi
  done
}
red fib      's/else n = 35;/else n = 18;/'
red integr   's/else n = 10000000;/else n = 2000;/'
red lists    's/else n = 1000;/else n = 50;/' 's/else niter = 20000;/else niter = 5;/'
red spectral 's/: 1000\);/: 10);/'
red chomp    's/ncol = 7;/ncol = 3;/' 's/nrow = 7;/nrow = 3;/'
red fftw     's/#define NRUNS \(100 \* 1000\)/#define NRUNS 2/'
red vmach    's/I\(WCONST, 30, 0, 0\)/I(WCONST, 12, 0, 0)/' \
             's/I\(WCONST, 12, 0, 0\),\n/I(WCONST, 6, 0, 0),\n/ if $. == 180' \
             's/I\(WCONST, 18, 0, 0\)/I(WCONST, 9, 0, 0)/'
