# CompCert

CompCert の `cfrontend/Cexec.v`（C の参照インタプリタ）を Java に抽出する。本家の OCaml 抽出（`ccomp -interp`）と、実行 trace と戻り値を比べるのが目標（proof-ninja/rocq#59）。

## 準備

menhir が必要（`opam install menhir`）。Stdlib を先にビルドしておく（`scripts/stdlib.sh`）。

```sh
compcert/setup.sh     # clone、configure、証明（約 3 分）、本家 ccomp のビルド
```

- テスト用の C プログラム（サブモジュール `test`、CompCert-small-tests）も取ってくる。
- 本家に `patches/dump-csyntax.patch` を当ててから ccomp をビルドする（下記「差分テスト」）。
- ビルドするのは `ccomp` だけ。ランタイムライブラリは `-interp` には要らず、arm64 macOS では `x86_64-linux` 向けのビルドが通らない。
- menhir が PATH に要る。opam スイッチに入っているなら `opam exec --switch=... -- compcert/setup.sh` で実行する。

- コミットとターゲット（`x86_64-linux`）は `scripts/versions.sh` で固定している。`Archi` のパラメータはターゲットで決まるので、差分テストでは両側のターゲットを揃える。
- 本家の configure は Rocq 9.0〜9.2 しか受け付けないので `-ignore-coq-version` を付けている。
- 既存のチェックアウトを使うときは `COMPCERT=/path/to/CompCert` を指定する。

## 抽出

```sh
compcert/extract.sh Cexec1    # out/cexec1/ に抽出し、classes/cexec1/ に javac
```

| ファイル | 内容 |
|---|---|
| `Cexec1.v` | `Cexec` の初期状態、1 ステップ、終了判定、`build_composite_env` と `make_program`、ドライバのセルフテスト用に手で組んだ 3 つのプログラム。本家 `extraction/extraction.v` と同じインライン指示を付ける |
| `Slice1.v` | `Integers` と `Maps` の一部（段階 3 の小さなスライス） |
| `Slice70.v` | `Archi` の NaN 関連 |

fork を更新したら `compcert/refresh.sh` で Stdlib と CompCert の `.vo` を作り直す（約 3 分）。

## 差分テスト

本家の `ccomp -interp`（OCaml 抽出の Cexec）と、Java に抽出した Cexec に同じ Csyntax の AST を与えて、標準出力と終了コードを比べる。

```sh
compcert/extract.sh Cexec1     # 抽出と javac（約 2 分）
compcert/difftest.sh           # regression と c（全体）
compcert/difftest.sh regression
compcert/difftest.sh c
compcert/difftest.sh path/to/foo.c ...
```

結果は `$WORK/difftest/` に置かれる。ファイルごとに、AST（`.sexp`）、両側の出力（`.ccomp.out` / `.java.out`）、正規化した出力（`.norm`）ができる。1 本でも食い違うかタイムアウトすると、終了コードは 1 になる。

**現状では proof-ninja/rocq#80（余帰納型 `world` の宣言）が必要。** `java_extraction` ブランチの fork では `world` の宣言の位置に文字列が出力され、Cexec1 の javac が通らない。#80 のブランチ（`fix/java-coinductive`）をビルドして、`ROCQ`（または `ROCQBIN`）でそれを指す。#80 がマージされたら、この注記は消す。

| ファイル | 内容 |
|---|---|
| `patches/dump-csyntax.patch` | 本家に `-dump-csyntax FILE` を足す。`driver/CsyntaxDump.ml`（約 300 行）と、`Driver.ml`・`Interp.ml` の数行。`.v` には触れない |
| `java/CsyntaxReader.java` | S 式を読み、抽出されたクラスをリフレクションで組み立てる |
| `java/DriverCompcert.java` | 本家 `Interp.ml` の既定動作に合わせたドライバ。引数なしで実行すると、`Cexec1.v` の 3 つのプログラムでセルフテストをする |
| `difftest.sh` | 両側を実行し、出力を正規化して比べる |
| `make-small-c.sh` | `test/c` のうち時間のかかる 7 本の、規模の定数だけを小さくした版を作る |

### AST の書き出し

- 書き出すのは `fixup_main` の後、つまり本家が実際に実行するプログラム。`int main(int argc, char **argv)` などは、本家がラッパーに書き換えてから実行するため。
- `prog_comp_env` は書き出さない。Java 側で、抽出した `make_program` を使って作り直す。
- 構成子は `(型名.構成子名 引数...)` の形で書き出す。抽出で名前が衝突して改名された構成子（`Ctypes.Tint` → `type.Tint0` など）は、読み込み側が、期待される型の中から「同名か、同名の後ろに数字が付いたもの」を探して見つける。

### ドライバ（本家 `Interp.ml` の既定動作に合わせた点）

- 遷移は、`do_step` が返す先頭のものを選ぶ（本家の既定。`-first` というオプションは無い）。
- trace レベル 1 の形式で、イベントの行（ステップ番号付き）と終了の行を出力する。
- 外部関数は `printf` だけ受け付ける。ほかの外部関数を呼ぶと、本家と同じく止まる（終了コード 126）。`printf` は C と同じ規則で書式を展開する。本家は `Event_syscall` の戻り値に展開後の文字列の長さを記録するので、展開しないと trace が一致しない。
- double の書式は、正確な値から偶数丸めする。Java の `String.format` は最短の 10 進表記にしてから丸めるので、C の `printf` と最後の桁がずれることがある（例：`(double)3.14f` の `%.15g`）。
- volatile 変数用の `world` は、本家と同じく `world_program` のメモリで作る。

### 出力の正規化

- 本家は OCaml の `Format` で出力するので、桁位置しだいで行が折り返されたり、イベントの行の前に空行が入ったりする。比べる前に、両側に同じ規則を当てる（`difftest.sh` のコメントを参照）。
- 止まった状態の詳細（どの呼び出しで止まったか）は、Java 側が出力しないので比べない。比べるのは「止まったこと」と、それまでの出力。

### ccomp に渡すフラグ

- `-stdlib $COMPCERT/runtime`：CompCert 自身の `stdarg.h` などを使う（本家 `test/regression/Makefile` と同じ）。
- `-fall`：regression と、ファイルを直接指定したときだけ付ける（struct の値渡しやビットフィールドなど。本家 `test/regression/Makefile` と同じ）。`test/c` には付けない（本家 `test/c/Makefile` と同じ）。
- macOS では、さらにプリプロセッサの指定を足す。ターゲットは `x86_64-linux` だが、プリプロセッサは macOS SDK のヘッダーを読むので、`-Wp,-arch,x86_64` で x86_64 向けに前処理させ、CompCert のパーサが受け付けない `__uint128_t`、属性、`_Nullable` などを `-D`/`-U` で消す（本家 configure が macOS ターゲットに付けるものと同じ）。両側は同じ AST を実行するので、比較の結果には影響しない。
- `CCOMPFLAGS` を指定すると、これらに追加される。

### 結果

2026-12-24 に、arm64 macOS で proof-ninja/rocq#80（`542a4f4`）を使って実行した結果。**70 本すべてが本家と一致した**（全体で約 70 秒）。

| 対象 | 本数 | 結果 |
|---|---|---|
| `test/regression` の `TESTS` | 46 | 全一致（計 28,232 行）。`funptr2` は両側とも止まる |
| `test/c`（そのまま実行） | 17 | 全一致。どれも本家が対応していない外部関数（`memset`、`calloc`、`sqrt`、`strlen` など）で止まるので、止まるまでの出力を比べている |
| `test/c`（`make-small-c.sh` で縮小） | 7 | 全一致。`spectral` は `sqrt` で止まる |

proof-ninja/java-extraction-targets#3 の段階 4（`x86_64-macos` で configure した CompCert `71262a2`）とも、本数と regression の行数が同じだった。

速さは、同じ規模の fib で本家の約 5〜6 倍遅い（段階 4 での測定。fib(25) は約 376 万ステップで、本家が 1.3 秒、Java が JVM の起動込みで 7.3 秒）。
