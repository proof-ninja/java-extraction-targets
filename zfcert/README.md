# ZFCert

[ZFCert](https://github.com/mir-ikbch/zfcert) の証明カーネル（certified セッション）を Java に抽出し、ランタイムで動かす（proof-ninja/rocq#28）。

回帰の基準は「javac のエラーがゼロ」かつ「ランタイム検証がすべて通る」こと。

## 準備

Stdlib を先にビルドしておく（`scripts/stdlib.sh`）。

```sh
zfcert/setup.sh     # clone して、Rocq のソース 9 ファイルを fork でコンパイル（数秒）
```

- コミットは `scripts/versions.sh` で固定している。
- 既存のチェックアウトを使うときは `ZFCERT=/path/to/zfcert` を指定する。
- fork を更新して `.vo` が読めなくなったら（`inconsistent assumptions`）、`scripts/stdlib.sh` と `zfcert/setup.sh` を実行し直す。

## 検証

```sh
zfcert/check.sh     # 抽出 → javac → DriverZfcert
```

| ファイル | 内容 |
|---|---|
| `ExtractZfcert.v` | 抽出のエントリポイント。ZFCert の `coq/ExtractProofState.v` から OCaml 専用の部分（`ExtrOcaml*` の import と `nat_to_decimal_string` の `Extract Constant`）を除いたもの。抽出する 50 定義は同じ |
| `DriverZfcert.java` | ランタイムドライバ。ZFCert の `src/self_test.ml` のうち、抽出カーネルを動かす部分（`start_with_constants` → `rule_step` → `solved` → `finalize`）を移植した |

抽出結果は `out/zfcert.java`、javac のログは `out/javac.log`、クラスファイルは `classes/` に出る。

### ランタイム検証の内容（12 件）

| テスト | 内容 |
|---|---|
| refl | `∀x, x = x` を `all_intro; equal_refl` で証明 → finalize → certificate が 2 ステップ → replay が通る |
| constants | `start_with_constants ["empty"]` で `empty = empty` を `equal_refl` で証明 → finalize（`self_test.ml` の移植） |
| fixed axiom | `∃e, ∀x, ¬(x ∈ e)` を `NFixedAxiomRule` で証明 → replay。ドライバで作った文字列とカーネル内部の文字列を照合する唯一のテストで、`Ascii` の LSB-first の符号化も確かめている |
| impl/hypothesis | `(p = p → p = p)` を `impl_intro H; hypothesis H` で証明 → replay |
| bad refl | `x = y` への `equal_refl` が `NCoreError` で拒否される |
| unknown hypothesis | 存在しない仮説名の参照が `NHypothesisNotFound` で拒否される |

### 対象範囲

対象は抽出カーネルだけで、`examples/` の `.zfp` スクリプトは実行しない。`.zfp` の実行には OCaml で書かれた表層（`Proof_session`、`Parser` など）が必要で、これは抽出の対象ではないため。

ZFCert は LCF 流の設計で、健全性を担保するのは Rocq で書かれて抽出される証明カーネルだけ。表層はスクリプトを基本ルールの列に翻訳する信頼されない補助層で、その出力はすべてカーネルの検査を通る。そのため、カーネルが Java で正しく動けば検証としては十分と考えている。

## 経緯

| 時点 | javac エラー | 内容 |
|---|---:|---|
| 2026-08-27、修正前 | 921 | proof-ninja/rocq#31（`String` のシャドウイング）401 件、#32（Record の宣言と使用の不整合とその波及）520 件 |
| #31 修正後 | 520 | 残りはすべて #32 系 |
| #32 修正後 | 0 | 独立したキャスト漏れは無かった |
| 2026-09-01、#34 マージ後 | 0 | ランタイム検証 12 件がすべて通った |
| 2026-12-17 | 0 | 12 件すべて通った。構成子のクラスが型のインタフェースの内側に入った（proof-ninja/rocq#51）のに合わせて、ドライバの参照を `zfcert.named_rule.NRAllIntro` のように直した |

この検証は以前 proof-ninja/rocq#37 で `doc/java-extraction/` に置こうとしていたもので、このレポジトリに移した。
