#!/bin/sh
# Differential test of the Java extraction of Cexec against `ccomp -interp`.
#
#   compcert/difftest.sh                 the whole suite (regression and c)
#   compcert/difftest.sh regression      test/regression, the TESTS of its Makefile
#   compcert/difftest.sh c               test/c; the programs that take minutes
#                                        are run reduced (make-small-c.sh)
#   compcert/difftest.sh FILE.c ...      the given files
#
# For each file: run `ccomp -interp -dump-csyntax` (patches/dump-csyntax.patch),
# run java/DriverCompcert.java on the dump with the extracted classes of
# Cexec1 (compcert/extract.sh Cexec1), and compare stdout and the exit status
# after normalization (see below). Results go to $WORK/difftest/.
# Exits 1 if any file differs or times out, 2 if the tests cannot be run
# (e.g. the test programs are missing).
set -u
# Make the given file names absolute before changing directory.
for a do
  shift
  case $a in regression|c|/*) ;; *) a=$PWD/$a ;; esac
  set -- "$@" "$a"
done
. "$(dirname "$0")/../scripts/env.sh"
cd "$TOP/compcert"

CCOMP=${CCOMP:-$COMPCERT/ccomp}
OUT=${OUT:-$WORK/difftest}
TIMEOUT=${TIMEOUT:-600}
JAVA_OPTS=${JAVA_OPTS:--Xss512m}
# CompCert's own stdarg.h etc., as test/regression/Makefile does.
CCOMPFLAGS="-stdlib $COMPCERT/runtime ${CCOMPFLAGS:-}"
# The target is x86_64-linux but the preprocessor reads the macOS SDK
# headers: preprocess for x86_64 and take out what CompCert's parser
# rejects, like configure does for the macOS targets. Both sides run the
# same dumped AST, so the headers do not affect the comparison.
if [ "$(uname -s)" = Darwin ]; then
  CCOMPFLAGS="$CCOMPFLAGS -Wp,-arch,x86_64 -U__SIZEOF_INT128__ -U__clang__ -U__BLOCKS__"
  CCOMPFLAGS="$CCOMPFLAGS -D__attribute__(x)= -D__asm(x)= -D_Nullable= -D_Nonnull="
fi

[ -x "$CCOMP" ] || { echo "no $CCOMP: run compcert/setup.sh" >&2; exit 2; }
[ -f classes/cexec1/Cexec1.class ] || { echo "no extracted classes: run compcert/extract.sh Cexec1" >&2; exit 2; }
# The driver, against the extracted classes; rebuilt when they are newer.
if [ ! -f classes/driver/DriverCompcert.class ] \
   || [ -n "$(find java classes/cexec1/Cexec1.class -newer classes/driver/DriverCompcert.class)" ]; then
  rm -rf classes/driver
  javac -J-Duser.language=en -cp classes/cexec1 -d classes/driver java/*.java || exit 2
fi
CP=classes/cexec1:classes/driver

TESTS=$COMPCERT/test
# Reduced versions of the slow programs of test/c.
SMALL=$OUT/c-small-src
SLOW="fib integr lists spectral chomp fftw vmach"

files() {
  case $1 in
    regression)
      # TESTS of test/regression/Makefile: the programs that run in the
      # interpreter and have expected output.
      awk '/^TESTS=/ { f = 1; sub(/^TESTS=/, "") }
           f { l = $0; sub(/\\$/, "", l); print l; if ($0 !~ /\\$/) exit }' \
        "$TESTS/regression/Makefile" | tr -s ' \t' '\n' | grep -v '^$' \
        | sed "s#^\(.*\)\$#$TESTS/regression/\1.c#" ;;
    c)
      rm -rf "$SMALL"
      ./make-small-c.sh "$TESTS/c" "$SMALL" >&2 || exit 2
      for f in "$TESTS"/c/*.c; do
        n=$(basename "$f" .c)
        case " $SLOW " in *" $n "*) echo "$SMALL/$n.c" ;; *) echo "$f" ;; esac
      done ;;
    *) echo "$1" ;;
  esac
}

# ccomp prints with OCaml's Format, which breaks long lines: join a line
# that starts with blanks to the previous one, on both sides.
JOIN='NR > 1 && /^[ \t]/ { sub(/^[ \t]+/, ""); line = line " " $0; next }
      NR > 1 { print line } { line = $0 } END { if (NR) print line }'
# Format also breaks the line before an event when the program output has
# moved its column (which ignores newlines) past the margin: drop an empty
# line that comes right before a "Time N:" line, on both sides.
DROPBLANK='/^$/ { blank++; next }
      { if (!(/^Time [0-9]+:/)) while (blank > 0) { print ""; blank-- } blank = 0; print }
      END { while (blank-- > 0) print "" }'
# When the program output does not end with a newline, whether Format
# breaks the line before the next event depends on the column: always
# start "Time N: ..." on its own line, on both sides.
SPLITTIME='s/(?<=.)(Time [0-9]+: (observable event|program terminated))/\n$1/g'

run_one() {  # run_one FILE.c DIR FLAGS
  c=$1; d=$2; flags=$3
  n=$(basename "$c" .c)
  # A dump left from a previous run must not be used if ccomp fails.
  rm -f "$d/$n.sexp"
  (cd "$(dirname "$c")" && "$CCOMP" $CCOMPFLAGS $flags -interp -dump-csyntax "$d/$n.sexp" "$(basename "$c")") \
    > "$d/$n.ccomp.out" 2> "$d/$n.ccomp.err"
  ce=$?
  if [ ! -s "$d/$n.sexp" ]; then
    echo "NODUMP $n (ccomp exit $ce, see $d/$n.ccomp.err)"; ng=$((ng + 1)); return
  fi
  start=$(date +%s)
  # perl's alarm instead of timeout(1), which macOS lacks; killed => 142
  perl -e 'alarm shift; exec @ARGV' "$TIMEOUT" java $JAVA_OPTS -cp "$CP" DriverCompcert "$d/$n.sexp" \
    > "$d/$n.java.out" 2> "$d/$n.java.err"
  je=$?
  secs=$(( $(date +%s) - start ))
  # The Java driver does not print the details of a stuck state.
  sed -e 's/^Stuck state.*/Stuck state/' -e '/^Stuck subexpression/d' "$d/$n.ccomp.out" \
    | awk "$JOIN" | sed -e 's/^Stuck state.*/Stuck state/' | perl -pe "$SPLITTIME" \
    | awk "$DROPBLANK" > "$d/$n.ccomp.norm"
  awk "$JOIN" "$d/$n.java.out" | perl -pe "$SPLITTIME" | awk "$DROPBLANK" > "$d/$n.java.norm"
  stuck=
  grep -q '^Stuck state' "$d/$n.java.norm" && stuck=", stuck"
  if [ "$je" = 142 ]; then
    echo "TIMEOUT $n (${TIMEOUT}s)"; ng=$((ng + 1))
  elif [ "$ce" = "$je" ] && cmp -s "$d/$n.ccomp.norm" "$d/$n.java.norm"; then
    echo "SAME $n (exit $je$stuck, ${secs}s, $(wc -l < "$d/$n.java.out" | tr -d ' ') lines)"; ok=$((ok + 1))
  else
    echo "DIFF $n (exit ccomp $ce, java $je, ${secs}s): diff $d/$n.ccomp.norm $d/$n.java.norm"
    ng=$((ng + 1))
  fi
}

[ $# -eq 0 ] && set -- regression c
ok=0; ng=0
for a in "$@"; do
  # -fall (struct passing, bitfields, ...) as in test/regression/Makefile;
  # test/c/Makefile compiles without it.
  case $a in
    regression) d=$OUT/$a; flags=-fall ;;
    c) d=$OUT/$a; flags= ;;
    *) d=$OUT/files; flags=-fall ;;
  esac
  mkdir -p "$d"
  d=$(cd "$d" && pwd)
  # `exit` in files only leaves the command substitution: check it here.
  list=$(files "$a") || { echo "cannot list the test programs of $a" >&2; exit 2; }
  [ -n "$list" ] || { echo "no test programs for $a in $TESTS: run compcert/setup.sh" >&2; exit 2; }
  for c in $list; do
    run_one "$c" "$d" "$flags"
  done
done
echo "$ok same, $ng not"
[ "$ng" -eq 0 ]
