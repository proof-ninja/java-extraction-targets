# Upstream projects and the commits the experiments were run against.
# Sourced by scripts/env.sh.

STDLIB_URL=https://github.com/rocq-prover/stdlib.git
STDLIB_COMMIT=ef537fe1ec475319b7f1132f9d04a7a754249183

COMPCERT_URL=https://github.com/AbsInt/CompCert.git
COMPCERT_COMMIT=2685140bf72c959446981fb99b5e44a8975021bc
# Archi's parameters depend on the target: use the same one on both sides
# of a differential test.
COMPCERT_TARGET=x86_64-linux

ZFCERT_URL=https://github.com/mir-ikbch/zfcert.git
ZFCERT_COMMIT=f07c145c61a9b1d98e5cbb1739f8196489e65fc4

QASMINFER_URL=https://github.com/kaist-plrg/QASMInfer.git
