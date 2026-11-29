# 0010 検証を、正しさを証明した catdoc-verify に任せる

2026-11-30 採用

## 状況

検証は `domain` の Java の関数で行っていた。その判定は圏の公理を確かめていなかった。

- 合成の結果がデータにないので、合成は「始点と終点が同じ射があるか」でしか見ず、欠けは警告にしていた
- 結合律と、自然変換の自然性は確かめていなかった
- 始点と終点が同じ射を、すべて恒等射とみなしていた

TS 版の [category-doc-tool](https://github.com/yokoyamadonuts/category-doc-tool) とも判定が違っていた。

そこで、検証器を Lean 4 で書き、判定の正しさを証明した [catdoc-verified](https://github.com/yokoyamadonuts/catdoc-verified) を作った。検証器は実行ファイル `catdoc-verify` として出し、標準入力の JSON を読んで、結果の JSON を標準出力に書く。

## 決定

検証を `catdoc-verify` に任せる。

- `catdoc-verified` を git submodule として `catdoc-verified/` に置き、commit `f6d06f9a2ef2fcc690477e9d83af662ee8da64d2` で版を固定する
- `category.yaml` に、恒等射の印 `identity: true` と、カテゴリごとの合成の表 `compositions` を足す。表の1行 `{first, then, result}` は `then∘first = result` を表す。恒等射との合成は単位律から決まるので書かない
- api の `CatdocVerifier` は、呼ぶたびに `catdoc-verify` を起動する。プロジェクトを JSON にして標準入力に渡し、標準出力の結果を `VerificationReport` に移す。標準入出力は UTF-8 で、標準入力は書き終えたら閉じる
- 判定と誤りの文言は `catdoc-verify` が決める。api では判定を足さず、文言を変えず、項目を並べ替えず、落とさない。`warnings` はいつも空の配列にする。`VerificationReport` の形は変えない
- 終了コードが 0 でない、標準出力が空、`{"error":...}` が返る、`catdoc.verifier.timeout`(既定 10 秒)を超える、のどれかなら検証の失敗とする。プロセスが残っていれば止め、HTTP 500 の Problem Details を返す。title は `Verification failed`、`detail` に理由を入れる

## 理由

- `catdoc-verify` には次の2つが証明してある。結果が `valid` になるのは、データが圏、関手、自然変換の法則を満たすとき、そのときに限る。出す誤りはどれも、データの中の本当の法則の破れを述べている
- 証明した関数と実際に動く関数が同じことは、`catdoc-verified` の CI が確かめる。取り込む側では、`catdoc-verify --commit` が submodule の commit と同じことをテストで確かめる
- 判定を1か所に置けば、TS 版も同じ実行ファイルを呼ぶことで、2つの版の判定と文言がそろう
- `domain` に JSON の依存を入れずに済む。`domain` は依存のない Java のまま残る

## 結果

- 合成の欠けは、警告ではなく誤りになった。例のデータに、恒等射の印、合成先の射、合成の表を足した
- `identity` を書かない古い YAML も取り込めるが、印がないので、検証で恒等射の欠けになる
- 誤りの文言は英語で、`catdoc-verify` が決める。変えるには `catdoc-verified` を直し、submodule の commit を上げる
- api のイメージに `catdoc-verify` を入れる。Dockerfile の最初の段で elan を入れて submodule からビルドする。イメージに `.git` は入らないので、commit は build-arg `CATDOC_COMMIT` で渡す。実行用のイメージは glibc のものにした。0011 を参照
- Gradle の `:api:test` は、先に `buildVerifier` で `catdoc-verify` をビルドする。手元でテストを流すにも Lean のツールチェーン(elan)が要る
- 検証のたびにプロセスを1つ起動する。いまの例のデータでは、起動を含めて1回 10 ms 未満。大きな圏では時間が急に伸びるので、タイムアウトを置いた

## 採らなかった案

- 共有ライブラリにして FFM で呼ぶ: Java 25 なら依存なしで呼べるので、最初はこの形で設計した。試作で、配布版の Lean のランタイムが Linux の共有ライブラリに入らないと分かった。`-ftls-model=local-exec` でビルドされており、`.so` に入れると初期化の途中で落ちる。`libleanshared` を一緒に配る形では、約 180 MB になった
- Java の実装を残し、`catdoc-verify` と突き合わせる: 動くのは証明していない Java の判定のままで、実装と証明の整合を保証できない。2つの判定を同じに保つ手間も残る
