# QASMInfer

[QASMInfer](https://github.com/kaist-plrg/QASMInfer)（量子回路の確率計算）を Java に抽出する。実数を `Double` に実現する指示（OCaml 用 `Extract.v` の Java 版）とドライバで、README の期待値と一致する結果が出ている。

移行待ち。抽出用の `.v`、ドライバ、上流へのパッチ（Rocq 9.3 で通らない証明 1 つを `Admitted` にする）と手順をここに移す。
