# java-extraction-targets

[proof-ninja/rocq](https://github.com/proof-ninja/rocq) の Java extraction（`java_extraction` ブランチ）を使って、既存の Rocq ライブラリを Java に抽出し、動かしてみる実験の置き場です。

Java extraction 本体の開発と小さな回帰テストは、これまでどおり proof-ninja/rocq で行います。ここに置くのは、外部のライブラリを使った規模の大きい実験です。

| ディレクトリ | 対象 | 状態 |
|---|---|---|
| [`compcert/`](compcert/) | [CompCert](https://github.com/AbsInt/CompCert) の `Cexec`（C の参照インタプリタ） | 抽出と javac が通る。本家 `ccomp -interp` との差分テスト（proof-ninja/rocq#59）は移行待ち |
| [`zfcert/`](zfcert/) | [ZFCert](https://github.com/mir-ikbch/zfcert) の証明カーネル | 抽出、javac、ランタイム検証 12 件が通る（proof-ninja/rocq#28） |
| [`qasminfer/`](qasminfer/) | [QASMInfer](https://github.com/kaist-plrg/QASMInfer) | 移行待ち |

## 方針

- 上流のソースはこのレポジトリに入れない。`scripts/versions.sh` に URL とコミットを書き、スクリプトで `_work/` に取ってくる。抽出した Java も生成物として commit しない（CompCert の抽出結果は、INRIA の非商用ライセンスの部分を含むので、LGPL では再配布できない）。
- ここに置くのは、自分たちで書いたもの（抽出用の `.v`、Java のドライバ、スクリプト、上流へのパッチ）だけ。
- 実験で Java extraction のバグが見つかったら、最小の再現を proof-ninja/rocq の test-suite に入れて、そちらで直す。

## 準備

抽出した Java のコンパイルと実行には JDK 25 以上が必要。

1. fork をビルドする。`make world` を使う（`dune build -p` は Corelib の digest が変わり、Stdlib と整合しなくなる）。

   ```sh
   git clone -b java_extraction https://github.com/proof-ninja/rocq.git
   cd rocq && make world -j 20
   ```

2. Stdlib を fork でビルドする（約 2 分）。`_work/stdlib` に取ってきて、`_work/rocq-path` 経由で参照する。

   ```sh
   scripts/stdlib.sh
   ```

3. 対象ごとの準備は、各ディレクトリの README を参照。

パスは環境変数で変えられる（`scripts/env.sh`）。相対パスを指定すると、スクリプトを呼び出したディレクトリから見たものとして扱う（既定値は、このレポジトリから見た場所）。fork は空白を含まないパスに置く（空白があると Stdlib をビルドできない）。

| 変数 | 既定値 | 意味 |
|---|---|---|
| `ROCQ` | `../rocq` | fork のチェックアウト |
| `ROCQBIN` | `$ROCQ/_build/install/default/bin/` | `rocq` コマンドの場所 |
| `WORK` | `./_work` | 上流のチェックアウト置き場 |
| `STDLIB` / `COMPCERT` / `ZFCERT` | `$WORK/...` | 既存のチェックアウトを使うときに指定 |
| `JOBS` | CPU の数 | 並列数 |

## fork を更新したとき

`plugins/extraction/` が変わると Corelib の `Extraction.vo` が変わり、それに依存する Stdlib と上流の `.vo` が読めなくなる（`inconsistent assumptions over library Corelib...`）。対象ごとの `refresh.sh` で作り直す。

## ライセンス

次の 2 つを除き、このレポジトリのファイルは LGPL-2.1（`LICENSE`）。上流のプロジェクトにはそれぞれのライセンスが適用される。

- `compcert/java/DriverCompcert.java`
- `compcert/patches/dump-csyntax.patch`

この 2 つは、CompCert の `driver/Interp.ml` と `driver/Driver.ml` をもとにしている。どちらも LGPL とのデュアルライセンスの対象ではないので、元と同じ INRIA Non-Commercial License Agreement（`compcert/LICENSE-INRIA`）で配布する。使えるのは教育、研究、評価などの非商用の目的に限られる。
