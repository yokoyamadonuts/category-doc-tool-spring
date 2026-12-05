# CatDoc for Spring

文書を圏論の対象、文書どうしの関係を射として扱い、文書群の構造を圏論の公理で検証するツールです。要件から仕様へ、設計から実装へといった層の対応を関手で表し、対応の漏れや食い違いを見つけます。

[category-doc-tool](https://github.com/yokoyamadonuts/category-doc-tool) の TypeScript 版を、Spring Boot と React で書き直し、画面を足しました。

![グラフの画面。インフラの3つの文書と関係を描き、選んだ文書の本文を横に出している](docs/images/graph.png)

## できること

| 画面 | 内容 |
|---|---|
| グラフ | カテゴリの文書と関係を描く。文書を押すと、メタデータと本文を出す |
| 検証 | 恒等射、射の参照、合成の表、単位律と結合律、関手の対応の漏れ、関手が射の向きと恒等射と合成を保つこと、自然変換の成分と自然性を確かめる。判定は、Lean 4 で正しさを証明した `catdoc-verify` が行う |
| 経路 | 同じカテゴリの2つの文書の間の最短経路と、深さ5までの全経路を出す |
| 追跡 | 関手をつなぎ、元の文書が最後の層まで届くかを表にする |

下の2枚は、設計から内部仕様への対応を1つ抜いたときの画面です。検証は抜けた対応を誤りとして示し、追跡の表はその文書の行が途中で切れます。

![検証の画面。関手 ImplementFunctor に、文書 design-auth-service の対応がないという誤りが出ている](docs/images/verification.png)

![追跡の表。認証システム要件の行が、内部仕様とインフラの欄で対応なしになっている](docs/images/traceability.png)

## 動かし方

Docker があれば、次のコマンドで画面、API、DB が立ち上がります。検証器は submodule の `catdoc-verified/` にあるので、submodule ごと取ってきます。

```bash
git clone --recurse-submodules https://github.com/yokoyamadonuts/category-doc-tool-spring.git
cd category-doc-tool-spring
CATDOC_COMMIT=$(git -C catdoc-verified rev-parse HEAD) docker compose up -d --build
```

- clone 済みなら、`git submodule update --init` で submodule を取ってきます。pull で submodule の pin が変わったときも、同じコマンドで合わせます
- api のイメージを作るときに、Lean のツールチェーンを入れて `catdoc-verify` をビルドします。初回は時間がかかります
- `CATDOC_COMMIT` は、イメージの中の `catdoc-verify --commit` が返す commit です。イメージに `.git` は入らないので、外から渡します。省くと `unknown` になります
- Docker のビルドは commit を `CATDOC_COMMIT` から取ります。dirty な submodule から作ったイメージも、clean な commit の印になります。イメージは clean なチェックアウトから作ってください
- 検証のタイムアウトは、環境変数 `CATDOC_VERIFIER_TIMEOUT`(設定 `catdoc.verifier.timeout`、既定 10 秒)で変えられます。たとえば `20s` と書きます

- 画面: http://localhost:18080
- API: http://localhost:18081/api/projects

例のデータを取り込むには、`category.yaml` と Markdown をフォルダごと zip にして送ります。画面からの取り込みはありません。

```bash
cd examples && zip -qr /tmp/dev-project.zip dev-project
curl -i -F file=@/tmp/dev-project.zip http://localhost:18080/api/projects
```

返った `Location` の下で、検証の結果、経路、追跡の表を引けます。

```bash
curl http://localhost:18080/api/projects/{id}/verification
curl "http://localhost:18080/api/projects/{id}/paths?from=infra-k8s-auth&to=infra-database"
curl "http://localhost:18080/api/projects/{id}/traceability?functors=specify-functor,design-functor"
```

API の全体は [openapi/openapi.yaml](openapi/openapi.yaml) にあります。

## 文書の書き方

`category.yaml` にカテゴリ、文書、関係、関手、自然変換を書きます。Markdown は front matter の `id` で文書に結びつき、本文として保存されます。

```yaml
categories:
  - id: requirements
    name: 要件
    objects:
      - { id: req-auth, title: 認証の要件, domain: requirements }
    morphisms:
      - { id: id-req-auth, name: id, source: req-auth, target: req-auth, identity: true }
  - id: specifications
    name: 仕様
    objects:
      - { id: spec-auth, title: 認証 API の仕様, domain: specifications }
      - { id: spec-user, title: ユーザー API の仕様, domain: specifications }
      - { id: spec-db, title: DB の仕様, domain: specifications }
    morphisms:
      - { id: id-spec-auth, name: id, source: spec-auth, target: spec-auth, identity: true }
      - { id: id-spec-user, name: id, source: spec-user, target: spec-user, identity: true }
      - { id: id-spec-db, name: id, source: spec-db, target: spec-db, identity: true }
      - { id: auth-uses-user, name: uses, source: spec-auth, target: spec-user }
      - { id: user-uses-db, name: uses, source: spec-user, target: spec-db }
      - { id: auth-uses-db, name: uses, source: spec-auth, target: spec-db }
    compositions:
      - { first: auth-uses-user, then: user-uses-db, result: auth-uses-db }
functors:
  - id: specify
    name: 要件から仕様へ
    sourceCategory: requirements
    targetCategory: specifications
    objectMapping: { req-auth: spec-auth }
    morphismMapping: { id-req-auth: id-spec-auth }
```

- 恒等射には `identity: true` を付けます。対象ごとにちょうど1つ要ります。書かない射は恒等射ではありません
- `compositions` は合成の表です。1行 `{first, then, result}` は、`first` の後に `then` をたどる合成 `then∘first` が `result` であることを表します
- 恒等射を除いて合成できる組は、すべて表に書きます。欠けていれば検証の誤りになります。恒等射との合成は単位律から決まるので書きません

完全な例は [examples/](examples/) にあります。取り込みは構造の誤りだけを 422 で弾き、公理の違反は保存して検証の画面で見せます。理由は [ADR 0007](docs/adr/0007-import-checks-structure-only.md) に書きました。

## 構成

```mermaid
flowchart LR
  browser[ブラウザ] --> web[web<br>nginx と React]
  web -- /api --> api[api<br>Spring Boot]
  api --> db[(MySQL 9.7)]
  api -- 標準入出力 --> verify[catdoc-verify<br>Lean 4]
```

| 場所 | 中身 |
|---|---|
| `domain/` | 圏、関手、自然変換のモデルと、経路探索、追跡の表。依存のない Java の record と純粋な関数 |
| `api/` | Spring Boot。application にユースケース、infrastructure に zip の読み込み、JdbcClient の保存、`catdoc-verify` の起動、web にコントローラー |
| `catdoc-verified/` | 検証器の git submodule。Lean 4 で書き、判定の正しさを証明してある。commit で版を固定する。判断は [ADR 0010](docs/adr/0010-verify-with-catdoc-verify.md) |
| `web/` | React。画面ごとに `src/features/` の下に置く |
| `e2e/` | Playwright。docker compose を相手に、API と画面を通す |
| `openapi/openapi.yaml` | API の正本。サーバーは契約テストで比べ、画面は型を生成する |

主な技術は Java 25、Spring Boot 4.1、MySQL 9.7、Flyway、Lean 4、React 19、React Router 8、TanStack Query、@xyflow/react、elkjs、TypeScript 7 です。版の一覧と選んだ理由は [設計書](docs/design.md) にあります。

## テスト

機能ごとに、外側のテストを先に書いて失敗を確かめ、その内側で単体テストを書いてから実装する、二重のテスト駆動で作りました。テストは4種類あります。

| 種類 | 確かめること |
|---|---|
| 単体 | 決まった入力に対する出力。ドメイン、検証器の呼び出し、取り込み、保存、API、画面を、例を挙げて確かめる |
| PBT | 乱数で作った入力でも成り立つ性質。自前の仕組み(Java)と fast-check(画面) |
| ミューテーション | 単体と PBT のテストが、コードの小さな書き換えに気づけるか。PIT(Java)と Stryker(画面) |
| E2E | 取り込みから4つの画面までを、docker compose を相手に Playwright で通す。18本 |

### 単体

| 対象 | 方法 |
|---|---|
| ドメイン | 既存版のテストのケースを JUnit のパラメータ化テストに移し、例のデータの受け入れテストを足した |
| 検証器の呼び出し | `CatdocVerifierTest` は実物の `catdoc-verify` を起動し、文言どおりに返すこと、日本語の ID、同時の8本の呼び出しを確かめる。偽の実行ファイルで、異常終了、空の出力、`error`、タイムアウトを確かめる。`VerifierVersionTest` は、`catdoc-verify --commit` が submodule の commit と同じかを確かめる |
| 取り込み、保存、API | 単体テストと、Testcontainers の MySQL 9.7 を相手にした HTTP の結合テスト。例のデータの検証の結果が `catdoc-verified/cases/*/expected.json` と同じかを確かめる |
| 仕様との一致 | springdoc の出力と `openapi.yaml` の操作と成功時の状態コードを比べる |
| 画面 | Vitest と Testing Library。グラフの配置は純粋な関数に分けて確かめる |

| 対象 | 必要なもの | コマンド |
|---|---|---|
| API とドメイン | Java 25、Docker、elan | `./gradlew build` |
| 画面 | Node 26 | `cd web && npm ci && npm run lint && npm run typecheck && npm test` |

`:api:test` は先に `catdoc-verified/scripts/build-exe.sh` で `catdoc-verify` をビルドするので、手元で `./gradlew build` を流すには Lean のツールチェーンを入れる elan が要ります。Lean の版は `catdoc-verified/lean-toolchain` に従って elan が入れます。

### PBT

- Java は自前の仕組み(`./gradlew build` に含まれる)。外のライブラリは使わない。理由は [ADR 0012](docs/adr/0012-in-house-pbt.md)。`domain` の testFixtures に、生成器の `Gen`、実行の `Pbt`、統計の `Statistics` がある
- 最短経路(`TraversalServiceProperties`): 長さがオラクルの最短の距離と同じこと。恒等射を含まない単純な経路であること。空になるのは届かないときだけであること
- 全経路(同じ `TraversalServiceProperties`): 短い順に並び、重複がなく、本数の上限以下であること。上限に届かないときは、オラクルの全列挙と同じ集合になること。どれも深さの上限以下で、最初の経路の長さが最短経路と同じこと。`maxDepth` は 0 から 6、`maxPaths` は 1 から 25 で回す
- 追跡(`TraceabilityServiceProperties`): 各行の対応先がオラクルと同じこと。行が元のカテゴリの文書ごとに1つで、順も同じこと。関手の ID が列の順であること。完了が、対応先の数と関手の数が同じときだけであること。つながらない列は `IllegalArgumentException` になること
- 検証器の入力の JSON が、グラフの中身と順を保つこと。実物の `catdoc-verify` の結果が、グラフの順に並び、全体の `valid` が項目の `valid` の論理積になること。保存して読み戻すと、順も含めて元のグラフと同じになること(`api`)
- オラクルは、調べる対象(`TraversalService`、`TraceabilityService`)を呼ばずに、同じ答えを別の方法で求める(経路は全列挙、追跡は関手の対応の表を直接たどる)
- 生成器は小さく保つ。経路の入力は、文書が 7 個、射が 14 本までで(追跡は、始点の文書が 5 個、関手の列が 4 本まで)、自己射、平行な射、恒等射の印のあるものとないもの、一覧にない文書を指す射を混ぜる。縮小(shrinking)はしないので、失敗した入力をそのまま読めるようにするため
- 入力の偏りは、性質ごとに統計を標準出力に出し(Gradle は `build/reports/tests` と `build/test-results` に残す)、下限を割ると落ちる。種 20261130 では、最短経路と全経路で、始点から終点に届く組が 35 から 39%、一覧にない文書を通る経路が 10 から 13%、本数の上限で打ち切る全経路が 12% 弱でした。追跡では、行が最後まで届くものが約 18%、関手の ID が昇順でない列が約 76% でした。下限は、届く組と届かない組が 20% ずつ以上、打ち切りが 5% 以上などです
- 試行は、`domain` の性質が 1000 回ずつ、Testcontainers を使う保存の性質が 50 回、実物の `catdoc-verify` を使う性質が 100 回、検証器の入力の性質が 200 回。1つのクラスは、どれも 1 秒未満(`domain` の 2 つが約 0.2 秒、保存が約 0.9 秒)です
- fast-check(`npm test` に含まれる): 検証の画面の要約の文(誤りと警告の数)、追跡の関手の連鎖、グラフの配置(文書ごとに1つの節点、恒等射でない射ごとに1本の辺、節点が重ならないこと)

種は、CI では固定し、手元では毎回変えます。失敗したときは、性質の名前、何回目の試行か、種、入力が出力に出ます。`PBT_SEED=<種>` をつけて回すと、同じ入力で再現できます。

```bash
# Java。環境変数 PBT_SEED(整数)を Gradle がテストに渡す
PBT_SEED=20261130 ./gradlew :domain:test --tests '*Properties' :api:test --tests '*Properties'
# 画面。整数で指定する(整数でない値は、気づかれないまま NaN になる)
cd web && FC_SEED=20261130 npm test
```

CI は `PBT_SEED` と `FC_SEED` を、どちらも 20261130 に固定しています。ミューテーションの job も同じです。

### ミューテーション

コードを小さく書き換えた変異を作り、テストが落ちて気づけるか(kill)を見ます。スコアは、kill した変異(タイムアウトを含む)を、作った変異の数で割った値です。

| 対象 | 道具 | スコア(PIT は 2026-12-05、Stryker は 2026-11-30 の測定) | 閾値 |
|---|---|---|---|
| domain(`dev.catdoc.domain.*`) | PIT 1.30.2 | 97%(71/73)。うち `TraversalService` が 27/28、`TraceabilityService` が 10/10 | 96 |
| api(`application`、`infrastructure.verifier`、`infrastructure.persistence`) | PIT 1.30.2 | 97%(204/210) | 97 |
| web(`graph/layout.ts`、`traceability/chain.ts`、`verification/summary.ts`、`api/queryClient.ts`) | Stryker 10.1.1 | 100%(135/135)(2026-11-30 の値)。ファイルごとに 79/79、21/21、14/14、21/21 | 99 |

- 閾値の方針は「測ったスコアから、変異1つ分を引いた値」です。測った値のままだと、変異が1つ増えただけで落ちます。タイミングに頼るテスト(割り込みや、閉じない標準出力)もあり、遅い環境で1つ取りこぼすことがあるので、1つ分の余裕を持たせています。PIT はスコアを四捨五入して整数にしてから閾値と比べるので、閾値は整数です。domain は 70/73(95.9%、四捨五入で 96)なら通り、69/73(94.5%、95)なら落ちます。api は 203/210(96.7%、97)なら通り、202/210(96.2%、96)なら落ちます。Stryker は種を固定すると結果が変わらないので、1つ引いた 99 にしました
- 対象はどれも 80% を超えています。80% に届かない場所はありません
- 1回にかかる時間は、手元の2026-12-05の計測で、PIT が domain で 10 秒、api で 3 分 28 秒、Stryker が約 1 分 21 秒(Stryker は 2026-11-30 の計測のまま)です。GitHub Actions(ubuntu-24.04)での 2026-11-30 の計測(過去の値で、PBT を替える前)では、1回目で、PIT の job が約 6 分(`./gradlew pitest` が 5 分 15 秒)、Stryker の job が約 1 分 36 秒でした。スコアは手元と同じです。キャッシュがないときは、これに依存のダウンロードと、`catdoc-verify` の Lean のビルドが加わります

スコアは、PBT を自前の仕組みに替える前の 2026-11-30 の測定と変わりません。kill できずに残している変異は、次の8つです。

| 場所 | 数 | 理由 |
|---|---|---|
| domain の `TraversalService.allPaths` で、探せないときに `found` を返す行 | 1 | 等価な変異。その分岐では `found` は必ず空で、呼び出し側は返ったリストを変えない |
| domain の `Validation.requireNonBlank` の戻り値 | 1 | 等価な変異。呼び出し側はどれも戻り値を使わない |
| api の `CatdocVerifier.run` の割り込みと後始末の `finally`(カバーなしの6つ) | 6 | javac が `finally` をコピーするため、PIT が束ねられないコピーが残る。残りは、後始末の途中で別のスレッドが割り込むか、結果を返した直後に割り込みが届かないと通らず、決まった順で起こせない |

実行のとき、次のことに気をつけてください。

- PIT: `pitest` は Gradle のキャッシュが効くタスクです。入力が同じなら2回目は UP-TO-DATE になるので、測り直すには `--rerun`(`./gradlew pitest --rerun`)をつけるか、`build/reports/pitest` を消します。PIT の下で動く PBT は、`PBT_SEED` を minion の JVM に渡します。なければ乱数の種で回ります
- Stryker: `inPlace: true` で、実際のソースに変異を書き込んで回し、終わると元に戻します。途中で止めると、変異を書いたままのソースが残るので、`git checkout -- web/src` で戻してください(TypeScript 7 には JS の API がなく、サンドボックスの複製が使えないためです)

```bash
./gradlew pitest                              # 報告は {domain,api}/build/reports/pitest/index.html
cd web && npm ci && npm run test:mutation     # 報告は web/reports/mutation/index.html
```

CI では [.github/workflows/mutation.yml](.github/workflows/mutation.yml) が回します。push や PR では回さず、手で起動(`workflow_dispatch`)するか、毎週月曜の 03:00 UTC に回ります。PIT は `--continue` をつけて回すので、domain と api のどちらかが閾値を割っても、もう一方の報告は作られます。報告は artifact(`pitest-reports`、`stryker-reports`)に上がり、PIT の報告は `domain/build/reports/pitest` と `api/build/reports/pitest` にモジュールごとに分かれて入ります。

### E2E

取り込み、4つの画面、不正な YAML の 422、存在しない ID の 404、一覧が空のとき、恒等射や合成の欠け、検証の API が 500 を返したときの画面、`examples/math-docs` の取り込みを確かめます。

| 必要なもの | コマンド |
|---|---|
| Node 26、起動した docker compose | `cd e2e && npm ci && npx playwright install chromium && npm test` |

### CI

GitHub Actions の [.github/workflows/ci.yml](.github/workflows/ci.yml) が、main への push と PR で `./gradlew build`、画面のテスト、E2E を回します。

画面の型は `cd web && npm run gen:api` で、README の画像は `cd e2e && npm run screenshots` で作り直せます。

## 既存版との違い

- 保存先を Neo4j から MySQL にし、画面を足した
- 検証を、Lean 4 で判定の正しさを証明した `catdoc-verify` に任せる。誤りの文言は `catdoc-verify` のものをそのまま返す
- 恒等射を `identity: true` の印で表し、合成の結果を合成の表 `compositions` に書く。検証は単位律、結合律、関手が合成を保つこと、自然性まで確かめ、合成の欠けは誤りにする。既存版は関手の恒等射の保存を ID の命名 `id-{文書}` で見ており、例の dev-project は命名が違うため、確かめずに通っていた
- 関手が射の向きを保つかを確かめる。既存版の例のデータには、向きの違う対応が含まれていた
- 自然変換の成分を、元と先のカテゴリから正しく引く
- 全経路を幅優先で探し、深さ5、最大20本で打ち切る

## 設計の記録

- [設計書](docs/design.md)
- [段階ごとの計画](docs/plans/)
- [判断の記録 ADR](docs/adr/)
