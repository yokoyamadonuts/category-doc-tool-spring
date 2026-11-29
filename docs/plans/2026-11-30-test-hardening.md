# テストの種類をそろえる 実装計画(計画 3)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 単体テスト、性質のテスト(PBT)、ミューテーションテスト、E2E の4種類をそろえる。足りない PBT とミューテーションテストを入れ、E2E の抜けを埋め、README の「テスト」に4種類とコマンドと最新のスコアを書く。

**Architecture:** Java は jqwik(PBT)と PIT(`info.solidsoft.pitest` の Gradle プラグイン)、画面は fast-check(PBT)と Stryker(Vitest の runner)。どれもテストの依存だけで、本番のコードの振る舞いは変えない。テストのための小さな切り出し(純粋な関数を外に出すなど)は許す。

**Tech Stack:** Java 25、Spring Boot 4.1.2(JUnit 6)、Gradle 9.8、Testcontainers、React 19、Vitest 5、Playwright。

**前提:** 計画 2(`docs/plans/2026-11-29-lean-verifier.md`)の作業が `feature/lean-verifier` に入っている(dc85855)。

## いまの状態(2026-11-30 の棚卸し)

| 種類 | あるもの | ないもの |
|---|---|---|
| 単体 | JUnit(domain 101、api 65)、Vitest(画面 31) | — |
| PBT | なし | jqwik、fast-check |
| ミューテーション | なし | PIT、Stryker |
| E2E | Playwright 16 本(取り込み、4つの画面、検証の正しい結果、恒等射の欠け、合成の欠け) | 検証が失敗したとき(500)の画面 |

## Global Constraints

- 本番のコードの振る舞いを変えない。テストを足すための切り出しは、振る舞いを変えない形で行う。
- 追加する依存はテスト用だけ(Gradle は `testImplementation`、npm は `devDependencies`)。版は Maven Central / npm の最新の安定版で、Java 25 と JUnit 6(Spring Boot 4.1.2 の BOM)と Vitest 5 で動くものを選び、動くことを確かめる。動かなければ理由を書いて止まる。
- PBT は CI で決まった種(seed)で回す。手元では乱数の種でよい。失敗したときは種が出力に出る。
- PBT の試行回数は控えめにする。Testcontainers を使うものは 1 プロパティあたり 50 回以下。
- ミューテーションテストの閾値(break threshold)は、測ったスコアから決める。対象のコードで 80% 以上を目指す。80% に届かない場所は、届かない理由(等価な変異など)を README に書く。
- ミューテーションテストは時間がかかるので、CI では push ごとには回さず、`workflow_dispatch` と週に1回の `schedule` の job にする。1回にかかった時間を測って README に書く。
- テストの名前は既存と同じく日本語。
- `catdoc-verified/` と `../catdoc-verified`、`../category-doc-tool` は変えない。

## Tasks

### Task 1: Java の PBT(jqwik)

**Files:**
- Modify: `api/build.gradle.kts`(必要なら `domain/build.gradle.kts`)
- Create: `api/src/test/java/dev/catdoc/api/infrastructure/verifier/VerifierInputProperties.java`、`CatdocVerifierProperties.java`、`api/src/test/java/dev/catdoc/api/infrastructure/persistence/JdbcProjectRepositoryProperties.java`、共有の生成器(`api/src/test/java/dev/catdoc/api/ProjectGraphArbitraries.java` など)

- [ ] **Step 1:** jqwik をテストの依存に足し、JUnit 6 の platform で jqwik のエンジンが動くことを確かめる(`@Property` が1本流れて数に入る)。
- [ ] **Step 2:** ランダムな `ProjectGraph` の生成器を書く。カテゴリ、対象、射(恒等射の印あり・なし、自己射を含む)、合成の表(重複した行、存在しない射を指す行を含む)、関手、自然変換。ID には ASCII と日本語と `∘` `→` `η` を混ぜる。
- [ ] **Step 3:** (a) `VerifierInput.from(graph)` を JSON に書き、読み戻して、すべてのカテゴリ、対象、射(`identity` を含む)、合成の行、関手の対応、自然変換の成分が、順も含めて元と同じことを確かめる。
- [ ] **Step 4:** (b) 本物の `catdoc-verify` に対して、ランダムなグラフの `verify` の結果が、最上位の `valid` = すべての項目の `valid` の論理積、項目の `valid` = `errors` が空、`warnings` はいつも空、項目の `id` と `name` がグラフのカテゴリ、関手、自然変換の順に並ぶ、を満たすことを確かめる。
- [ ] **Step 5:** (c) Testcontainers の MySQL を相手に、ランダムなグラフ(重複した合成の行、恒等射の印を含む)を `JdbcProjectRepository` で保存して読み戻し、元と同じことを確かめる。試行は 50 回以下。
- [ ] **Step 6:** CI で種を固定する仕組み(システムプロパティか環境変数で jqwik の種を渡す)を入れる。`./gradlew build` が通る。
- [ ] **Step 7:** commit `test: jqwik で検証器の入力、検証の結果、保存の性質を確かめる`。

### Task 2: 画面の PBT(fast-check)

**Files:**
- Modify: `web/package.json`、`web/package-lock.json`、`web/src/features/verification/VerificationView.tsx`(数え方を純粋な関数に切り出すだけ)
- Create: `web/src/features/verification/summary.ts`、`summary.test.ts`、`web/src/features/graph/layout.property.test.ts`、`web/src/features/traceability/chain.property.test.ts`

- [ ] **Step 1:** fast-check を `devDependencies` に足す。
- [ ] **Step 2:** `VerificationView` の誤りと警告の数え方を `summary.ts` の純粋な関数に切り出す(画面の出力は変えない。既存の `VerificationView.test.tsx` がそのまま通る)。
- [ ] **Step 3:** 性質のテストを書く。`summary`: 数は全項目の `errors` と `warnings` の長さの和、`valid` の報告なら文言は「すべての検証を通りました」。`layoutGraph`: 対象ごとにノードが1つ、恒等射でなく両端がグラフにある射ごとに辺が1つ、描かない恒等射の数 = 恒等射の数、ノードが重ならない。`nextCandidates`: 鎖が空ならすべて。そうでなければ、候補はどれも鎖の最後の関手の先のカテゴリを元とし、鎖にまだない関手で、その条件を満たす関手はすべて候補に入る。鎖の最後の ID が一覧にないなら空。
- [ ] **Step 4:** CI で種を固定する(`fc.configureGlobal` を環境変数から読むなど)。`npm run lint && npm run typecheck && npm test` が通る。
- [ ] **Step 5:** commit `test: fast-check で画面の純粋な関数の性質を確かめる`。

### Task 3: Java のミューテーションテスト(PIT)

**Files:**
- Modify: `domain/build.gradle.kts`、`api/build.gradle.kts`、足りないテスト

- [ ] **Step 1:** `info.solidsoft.pitest` プラグインと JUnit 5/6 用のプラグインを入れ、domain(`dev.catdoc.domain.*`)と api の `dev.catdoc.api.application.*`、`dev.catdoc.api.infrastructure.verifier.*`、`dev.catdoc.api.application.importing.*`、`dev.catdoc.api.infrastructure.persistence.*` を対象にする。`./gradlew pitest` で両方が流れる。
- [ ] **Step 2:** 測る。生き残った変異を読み、意味のあるものはテストを足して殺す。等価な変異は理由を記録する。
- [ ] **Step 3:** 測ったスコアから `mutationThreshold` を決める(目標 80% 以上)。報告は HTML と XML。
- [ ] **Step 4:** `./gradlew build` は PIT を含まない(時間のため)。`./gradlew pitest` で回す。
- [ ] **Step 5:** commit `test: PIT でミューテーションテストを入れ、生き残った変異を殺す`。

### Task 4: 画面のミューテーションテスト(Stryker)

**Files:**
- Modify: `web/package.json`、`web/package-lock.json`、足りないテスト
- Create: `web/stryker.config.mjs`

- [ ] **Step 1:** Stryker と Vitest の runner を入れ、`web/src/features/**` の純粋なロジック(`layout.ts`、`chain.ts`、`summary.ts` など。React の部品は除く)を対象にする。`npm run test:mutation` で流れる。
- [ ] **Step 2:** 測る。生き残った変異を読み、意味のあるものはテストを足して殺す。
- [ ] **Step 3:** 測ったスコアから `thresholds.break` を決める(目標 80% 以上)。
- [ ] **Step 4:** commit `test: Stryker で画面のミューテーションテストを入れ、生き残った変異を殺す`。

### Task 5: E2E の抜けを埋める

**Files:**
- Modify: `e2e/tests/*.spec.ts`

- [ ] **Step 1:** いまの E2E が、取り込み → 4つの画面 → 検証(正しい結果、恒等射の欠け、合成の欠けを文言どおり)を通していることを確かめ、抜けを書き出す。
- [ ] **Step 2:** 検証が失敗したとき(API が 500 の Problem Details を返す)、検証の画面が「検証の結果を読み込めませんでした」を出すことを確かめるテストを足す。docker compose の既定の構成では検証器を失敗させられないので、Playwright の `page.route` で `/verification` の応答を 500 の Problem Details に差し替える(API 側の 500 は `VerificationFailureIntegrationTest` が確かめている)。
- [ ] **Step 3:** Step 1 で見つけたほかの抜けを足す(例: math-docs の取り込みと検証)。
- [ ] **Step 4:** 立ち上げた docker compose を相手に `cd e2e && npm test` が全部通る。
- [ ] **Step 5:** commit `test: 検証が失敗したときの画面の E2E を足す`。

### Task 6: CI と README

**Files:**
- Modify: `.github/workflows/ci.yml`、`README.md`、`docs/design.md`(「テスト」があれば)

- [ ] **Step 1:** CI の既存の job で PBT の種を固定する。ミューテーションテストの job(`workflow_dispatch` と週に1回)を足す。`./gradlew pitest` と `cd web && npm run test:mutation`。報告を artifact に上げる。
- [ ] **Step 2:** README の「テスト」に、単体、PBT、ミューテーション、E2E を、何を確かめるか、コマンド、最新のミューテーションのスコアと1回の時間とともに書く。
- [ ] **Step 3:** YAML として読めることを確かめる。`./gradlew build` と web のテストをもう一度通す。
- [ ] **Step 4:** commit `docs: テストの4種類とミューテーションのスコアを README に書き、CI にミューテーションの job を足す`。
