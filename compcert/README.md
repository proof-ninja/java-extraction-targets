# CompCert

CompCert の `cfrontend/Cexec.v`（C の参照インタプリタ）を Java に抽出する。本家の OCaml 抽出（`ccomp -interp`）と、実行 trace と戻り値を比べるのが目標（proof-ninja/java-extraction-targets#3）。

## 準備

menhir が必要（`opam install menhir`）。Stdlib を先にビルドしておく（`scripts/stdlib.sh`）。

```sh
compcert/setup.sh     # clone、configure、証明（約 3 分）、本家 ccomp のビルド
```

- コミットとターゲット（`x86_64-linux`）は `scripts/versions.sh` で固定している。`Archi` のパラメータはターゲットで決まるので、差分テストでは両側のターゲットを揃える。
- 本家の configure は Rocq 9.0〜9.2 しか受け付けないので `-ignore-coq-version` を付けている。
- 既存のチェックアウトを使うときは `COMPCERT=/path/to/CompCert` を指定する。

## 抽出

```sh
compcert/extract.sh Cexec1    # out/cexec1/ に抽出し、classes/cexec1/ に javac
```

| ファイル | 内容 |
|---|---|
| `Cexec1.v` | `Cexec` の初期状態、1 ステップ、終了判定と `build_composite_env`。本家 `extraction/extraction.v` と同じインライン指示を付ける |
| `Slice1.v` | `Integers` と `Maps` の一部（段階 3 の小さなスライス） |
| `Slice70.v` | `Archi` の NaN 関連 |

fork を更新したら `compcert/refresh.sh` で Stdlib と CompCert の `.vo` を作り直す（約 3 分）。

## 差分テスト（移行待ち）

段階 4 では、70 本の C プログラムで本家と一致した（proof-ninja/rocq#59 の報告を参照）。次のものをここに移す予定。

- 本家に足す `-dump-csyntax` オプション（Csyntax の AST を S 式で書き出す）のパッチ
- S 式から抽出済みのクラスを組み立てる Java 側の読み込み
- 本家 `Interp.ml` に合わせたドライバ（`printf`、volatile 変数用の `world`、trace の出力形式）
- 出力の正規化と比較のスクリプト
