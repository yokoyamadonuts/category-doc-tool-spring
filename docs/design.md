# CatDoc for Spring 設計書

2026年10月23日。[category-doc-tool](https://github.com/yokoyamadonuts/category-doc-tool) の TypeScript 版を、Spring Boot と React で書き直し、画面を足したもの。

## 目的

文書を圏論のオブジェクト、文書どうしの関係を射として扱い、文書群の構造を圏論の公理で検証する。要件から設計、設計からテストへの対応を関手で表し、対応の漏れを見つける。

既存版との違いは3つ。保存先を MySQL にしたこと、ブラウザで構造を見て検証できる画面を足したこと、検証を Lean で正しさを証明した `catdoc-verify` に任せたこと。

## 範囲

作るもの:

- 経路探索と追跡の表を求めるドメイン
- 圏論の検証。Lean 4 で書き、判定の正しさを証明した `catdoc-verify` に任せる。git submodule の `catdoc-verified/` からビルドする
- API からの取り込み。`category.yaml` と Markdown をまとめた zip を受け取る
- REST API
- 画面4種: グラフの表示、検証の結果、経路の探索、追跡の表

作らないもの: CLI、MCP サーバー、画面からの取り込み、公開のデモ環境。

## 構成

docker compose で3つのコンテナを動かす。

| コンテナ | 中身 |
|---|---|
| web | React のビルド結果を nginx で配る。`/api` は api に中継する |
| api | Spring Boot。REST API だけを持つ。検証のたびに、イメージに入れた `catdoc-verify` を起動する |
| db | MySQL |

## 版

2026年10月23日時点の公式情報で確認した。

| 領域 | 版 | 判断 |
|---|---|---|
| Java | 25 LTS | 最新は 27 だが、Spring Framework が全面サポートするのは LTS だけ |
| Spring Boot / Framework | 4.1.2 / 7.0.10 | |
| 依存の版 | Spring Boot の BOM に従う | 上書きすると組み合わせの保証が外れる |
| ビルド | Gradle 9.8.2、Kotlin DSL | |
| DB | MySQL 9.7 LTS | イメージは `mysql:9.7`。Flyway で動かなければ 8.4 LTS に下げる |
| テスト | JUnit 6、AssertJ、Mockito、Testcontainers 2.0、ArchUnit 1.5 | |
| API の文書 | springdoc-openapi 3.1 | |
| 取り込み | Jackson 3 の YAML | front matter も YAML として読む。本文は描画しないので Markdown の解析器は使わない |
| 実行環境 | eclipse-temurin:25-jre | `catdoc-verify` が glibc に動的にリンクするので、Alpine をやめた。ADR 0011 |
| 検証器 | catdoc-verify(Lean 4 v4.36.0) | submodule の commit `f6d06f9` で固定する。ADR 0010 |
| TypeScript | 7.0 | |
| 画面 | React 19.3、Vite 8、React Router 8.4、TanStack Query 5 | React Router は 8.5.0 の公開から2週間たっていないので 8.4.0 にした |
| グラフ描画 | @xyflow/react 12、elkjs 0.12 | 配置と矢印の経路を ELK で求め、React Flow で描く。ELK は Web Worker で動かす |
| 検査とテスト | oxlint 1.89、Vitest 5、Playwright 1.64 | oxlint は Vite の公式テンプレートの標準。TypeScript の API を使わないので、TS 7 だけで済む。2026-10-23 に ESLint 10 から切り替えた |
| Node | 26 | 2026年10月28日に LTS になる |
| 配信 | nginx:1.30-alpine | |

## API

`openapi.yaml` を正本にする。

- 画面は `openapi-typescript` で型を生成し、`openapi-fetch` で呼ぶ
- サーバーのコントローラーは手で書く。springdoc の出力と `openapi.yaml` を CI で比べ、ずれたら落とす

1回の取り込みをプロジェクトと呼ぶ。プロジェクトの下に、カテゴリ、文書、関係、関手、自然変換を置く。

| メソッドとパス | 役割 |
|---|---|
| `POST /api/projects` | zip を取り込む。`201` と、相対の `Location` を返す |
| `GET /api/projects` | プロジェクトの一覧 |
| `GET /api/projects/{id}` | カテゴリ、関手、自然変換の一覧 |
| `DELETE /api/projects/{id}` | プロジェクトを消す |
| `GET /api/projects/{id}/categories/{categoryId}/graph` | カテゴリの文書と関係 |
| `GET /api/projects/{id}/objects/{objectId}` | 文書の本文 |
| `GET /api/projects/{id}/verification` | カテゴリ、関手、自然変換の検証の結果 |
| `GET /api/projects/{id}/paths?from=&to=` | 同じカテゴリの2つの文書の間の経路 |
| `GET /api/projects/{id}/traceability?functors=F,G` | 関手をつないだ追跡の表 |

エラーは RFC 9457 の Problem Details で返す。

| 状況 | 状態 |
|---|---|
| パラメータの誤り | 400 |
| 存在しない | 404 |
| zip が大きすぎる | 413 |
| YAML の形式違反、参照切れ | 422。誤りを `errors` 配列に並べる |
| 検証器の失敗 | 500。title は `Verification failed`、`detail` に理由を入れる |
| 想定外 | 500。内部の情報は返さない |

## コードの層

Gradle のサブプロジェクトを2つ置く。

- `domain`: 依存のない素の Java。モデルは record で表し、経路探索と追跡の表を純粋な関数で持つ。検証は持たない
- `api`: Spring Boot。中を3層に分け、依存の向きを ArchUnit で検査する
  - `application`: ユースケースと、保存と検証のためのインターフェース(`ProjectRepository`、`Verifier`)
  - `web`: コントローラーと DTO
  - `infrastructure`: JdbcClient による保存、zip、YAML、Markdown の読み込みと、`catdoc-verify` の起動

画面は `web/src/features/` の下に、graph、verification、paths、traceability を置く。

## 取り込み

1. zip を受け取る。送信10MB、展開後の合計50MB、ファイル1,000個を上限にする。展開した量は実際に読んだ量で数える。絶対パス、`..`、`\` を含む名前は弾く
2. `category.yaml` がちょうど1つあり、その場所を根とする。front matter に `id` を持つ Markdown を、その文書の本文にする
3. ドメインのモデルを組み立て、保存と参照に要る構造を確かめる。必須の項目、ID の重複、存在しないカテゴリや関手への参照を弾く。圏論の公理の違反は弾かず、検証で見せる
4. 1つのトランザクションで保存する

## 検証と経路

検証の結果は保存せず、毎回 `catdoc-verify` に求める。`catdoc-verify` は Lean 4 で書いた検証器で、結果が `valid` になるのはデータが圏、関手、自然変換の法則を満たすとき、そのときに限ること、出す誤りがどれも本当の法則の破れであることを証明してある。確かめるのは次のとおり。

- カテゴリ: 対象ごとに `identity: true` の射がちょうど1つあり、その対象の自己射であること。射の始点と終点。合成の表の各行が射を指し、合成でき、端点が合い、重複しないこと。恒等射を除く合成できる組がすべて表にあること。単位律と結合律
- 関手: 元と先のカテゴリの存在、文書と射の対応の完全性、対応先の存在、射の向き、恒等射、合成の保存
- 自然変換: 元と先の関手とカテゴリ、成分の過不足と向き、自然性

合成の表の1行 `{first, then, result}` は `then∘first = result` を表す。恒等射との合成は単位律から決まるので書かない。

api の `CatdocVerifier` は、呼ぶたびに `catdoc-verify` を起動し、プロジェクトを UTF-8 の JSON にして標準入力に渡し、標準出力の結果を `VerificationReport` に移す。判定を足さず、文言を変えず、項目を並べ替えず、落とさない。`warnings` はいつも空の配列。終了コードが 0 でない、標準出力が空、`{"error":...}` が返る、タイムアウトを超える、のどれかなら、プロセスが残っていれば止め、500 を返す。実行ファイルの場所は設定 `catdoc.verifier.path`(イメージでは `/app/bin/catdoc-verify`)、タイムアウトは `catdoc.verifier.timeout`(既定 10 秒)。

経路は最短経路と、深さ5まで・最大20本の全経路を返す。`identity: true` の射はたどらない。

既存版から変えた点。検証は上のとおり `catdoc-verify` に任せた。第2段階では Java で書き直し、始点と終点が同じ射を恒等射とみなし、合成の欠けを警告にしていたが、どちらもやめた。全経路は DFS ではなく BFS で探し、上限で打ち切っても短い経路が残るようにする。詳しくは `docs/plans/2026-10-23-phase2-domain.md` と ADR 0010。

## DB

表はプロジェクト、カテゴリ、文書、関係、合成の表、関手、関手の対応、自然変換、自然変換の成分。主キーは `project_id` から始める。外部キーは各表から `projects` への1本だけにして `ON DELETE CASCADE` を付け、表どうしの参照は取り込みで確かめる。ID の列は大文字と小文字を区別する `utf8mb4_bin` にする。スキーマは Flyway で管理する。

関係の表には恒等射の印 `is_identity` の列がある。合成の表の主キーは `(project_id, category_id, position)` で、同じ組の行が2つあっても書いた順のまま保存する。合成の表の参照は取り込みでは確かめず、検証で示す。

## テスト

外側の E2E から書き、その内側でユニットテストを書いてから実装する、二重のテスト駆動で進める。

| 対象 | 方法 |
|---|---|
| E2E | docker compose で全体を立て、例のデータを取り込み、Playwright で画面を通す。機能ごとに最初に書く |
| ドメイン | 既存版のテストのケースを JUnit のパラメータ化テストに移す |
| 検証器の呼び出し | 実物の `catdoc-verify` を起動し、文言どおりに返すこと、日本語の ID、同時の呼び出しを確かめる。偽の実行ファイルで、異常終了、空の出力、`error`、タイムアウトを確かめる。`--commit` が submodule の commit と同じかも確かめる |
| 保存と API | Testcontainers の MySQL 9.7 で、HTTP から通しで確かめる。例のデータの検証の結果を `catdoc-verified/cases/*/expected.json` と比べる |
| 仕様との一致 | springdoc の出力と `openapi.yaml` を比べる |
| 層の依存 | ArchUnit |
| 画面 | Vitest と Testing Library |
| PBT | Java は自前の仕組み(`domain` の testFixtures の `Gen`、`Pbt`、`Statistics`。0012)で、最短経路、全経路、追跡の性質をオラクルと比べ、検証器の入力、検証の結果、保存も確かめる。画面の純粋な関数は fast-check。種は `PBT_SEED` と `FC_SEED` で、CI では固定する |
| ミューテーション | PIT(domain と api)と Stryker(画面の純粋な関数)。閾値は測ったスコアから変異1つ分を引く(PIT は四捨五入した整数で比べる)。CI では週に1回と手動で回す。結果は README |

## CI と依存の更新

- GitHub Actions で、バックエンド、画面、仕様の一致、E2E を回す。`.github/workflows/ci.yml`
- ミューテーションテストは時間がかかるので、push や PR では回さず、別の workflow で週に1回と手動に回す。`.github/workflows/mutation.yml`
- 依存の更新は Renovate で行い、公開から日の浅い版を入れない待ち期間を置く

## 判断の記録

`docs/adr/` に ADR を置く。一覧は [docs/adr/README.md](adr/README.md)。

## 進め方

1. 骨組み: リポジトリ、ビルド、docker compose、最初の E2E
2. ドメインとそのテスト
3. 取り込み、保存、API
4. 画面4種
5. CI、README、ADR
