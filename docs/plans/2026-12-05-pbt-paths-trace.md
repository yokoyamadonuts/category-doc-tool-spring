# 経路と追跡に PBT を広げる 実装計画(計画 4)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** domain の `TraversalService`(最短経路、全経路)と `TraceabilityService`(追跡)に、jqwik の性質のテストを足す。どの性質も、テストの中に書いた独立した答え(オラクル)と比べ、調べる対象のコードを答えに使わない。そのあと PIT を回し直し、前と後のスコアを README に書く。

**Architecture:** domain に Gradle の `java-test-fixtures` を入れ、jqwik の生成器と種の仕組みを `domain/src/testFixtures` に置く。domain のテストと api のテストの両方がそれを使う。domain の本番のコード(`src/main`)には依存を足さない。

**Tech Stack:** Java 25、Gradle 9.8、JUnit 6(junit-bom 6.0.3)、jqwik 1.10.2、PIT 1.30.2。

**前提:** main(67f7924)から切った `feature/pbt-paths-trace`。計画 3(`docs/plans/2026-11-30-test-hardening.md`)の jqwik、PIT、CI の種(`JQWIK_SEED=20261130`)が入っている。

## いまの状態(2026-12-05)

- domain のテストは JUnit の例だけ。jqwik は api にだけある(`api/src/test/java/dev/catdoc/api/ProjectGraphArbitraries.java`、`SeedFromSystemProperty.java`、`api/src/test/resources/META-INF/services/net.jqwik.api.lifecycle.LifecycleHook`)。
- PIT(domain、変更の前、`./gradlew :domain:pitest --rerun`): domain 全体 71/73(97%)。`TraversalService` 27/28(生き残りは、探せないときに `found` を返す行の等価な変異1つ)、`TraceabilityService` 10/10。

## Global Constraints

- 本番のコード(`domain/src/main`、`api/src/main`)を変えない。性質のテストで本番の不具合が見つかったら、直さずに止まり、報告に書く。
- domain の本番のコードは依存を持たない。jqwik は `testFixturesApi` と `testImplementation` だけ。
- どの性質も、テストの中に書いたオラクル(素朴な幅優先探索、単純な経路の全列挙、関手の対応を順に引くだけの計算)と比べる。オラクルの中で `TraversalService` と `TraceabilityService` を呼ばない。
- 生成器は、閉路、恒等射の印のない自己射、恒等射の印のある自己射でない射、届かない文書、平行な射(同じ始点と終点を持つ別の射)を作る。jqwik の `Statistics` で、それぞれが出た割合と、(from, to) の組のうち届くものの割合を出し、`coverage` で一定以上出ることを確かめる。
- 射の始点と終点は、文書の一覧にない ID を指すこともある(取り込みは射の端の参照を確かめず、検証が誤りとして示す)。経路の探索はいま、一覧にない ID も途中の節点としてたどるので、オラクルも同じに扱う(from と to だけは一覧になければ空)。
- `allPaths` の `maxDepth` は 0 から 6、`maxPaths` は 1 から 25 で回す。`maxPaths` が 0 以下のときの振る舞いは性質に入れない(API は 5 と 20 でしか呼ばない)。
- 種は計画 3 と同じ仕組み。環境変数 `JQWIK_SEED` があればその種、なければ乱数の種。失敗した試行の記録(`jqwik.database`)は `build` の下に置く。
- テストの名前、コメント、README は日本語。既存の書き方(`ProjectGraphArbitraries` の Javadoc、README の「テスト」)に合わせる。
- `catdoc-verified/`、`../catdoc-verified`、`../category-doc-tool` は変えない。

## Tasks

### Task 1: domain に jqwik と共有の生成器を入れる

**Files:**
- Modify: `domain/build.gradle.kts`、`api/build.gradle.kts`、`api/src/test/java/dev/catdoc/api/ProjectGraphArbitraries.java`
- Move: `api/src/test/java/dev/catdoc/api/SeedFromSystemProperty.java` → `domain/src/testFixtures/java/dev/catdoc/domain/testing/SeedFromSystemProperty.java`、`api/src/test/resources/META-INF/services/net.jqwik.api.lifecycle.LifecycleHook` → `domain/src/testFixtures/resources/META-INF/services/…`(中身のクラス名を新しい場所に合わせる)
- Create: `domain/src/testFixtures/java/dev/catdoc/domain/testing/DomainArbitraries.java`

- [ ] **Step 1:** domain に `java-test-fixtures` を入れ、`testFixturesApi("net.jqwik:jqwik:1.10.2")`、`testImplementation` にも jqwik を足す。domain の `tasks.test` で、`JQWIK_SEED` を `catdoc.pbt.seed` に渡し、`jqwik.database` を `build/jqwik-database` にする(api と同じ)。api は `testImplementation(testFixtures(project(":domain")))` を足す。
- [ ] **Step 2:** 種の仕組みを testFixtures に移し、api の側を消す。api の性質のテストが、移した後も種を受け取ることを確かめる(`JQWIK_SEED=1 ./gradlew :api:test --tests '*Properties*'` の出力の種が 1)。
- [ ] **Step 3:** `DomainArbitraries` に、ID と名前の生成器(api の `ID_CHARS`、`ids()`、`names()` を移す)を置き、`ProjectGraphArbitraries` はそれを使う。api の性質のテストの振る舞いは変えない。
- [ ] **Step 4:** `DomainArbitraries` に経路の探索のための生成器を足す。文書 1 から 7 個、射 0 から 14 本。射の端は多くは文書を指し、ときどき一覧にない ID を指す。恒等射の印は、自己射にもそうでない射にも付きうる。平行な射が出やすいよう、ときどき既にある射と同じ端の射を足す。射の ID はカテゴリの中で一意。from と to は、多くは文書の ID、ときどき同じ ID、ときどき一覧にない ID。
- [ ] **Step 5:** 追跡のための生成器を足す。元のカテゴリ(文書 0 から 5 個)と、つながった関手の列(1 から 4 本、カテゴリ c0→c1→…、自分に戻る関手も含む)。対応は部分的で、ときどき先のカテゴリにない ID を指す。つながらない列(空の列、最初の関手の元が違う、途中の元と先が合わない)を別の生成器で作る。
- [ ] **Step 6:** `./gradlew build` が通る。commit `test: domain に jqwik と共有の生成器を入れる`。

### Task 2: 最短経路と全経路の性質

**Files:**
- Create: `domain/src/test/java/dev/catdoc/domain/TraversalServiceProperties.java`

- [ ] **Step 1:** オラクルを書く。恒等射の印のない射だけをたどる素朴な幅優先探索(最短の距離)と、深さ `maxDepth` までの単純な経路(同じ節点を2度通らない、from にも戻らない)をすべて列挙する深さ優先探索。from と to が同じとき、どちらかが文書の一覧にないときは、どちらも空。
- [ ] **Step 2:** `shortestPath(category, from, to)` の性質: 結果は経路(隣り合う射の終点と始点が一致し、from で始まり to で終わる)、恒等射の印のある射を含まない、同じ節点を2度通らない。空になるのは、from == to、どちらかが文書でない、to に届かない、のときだけ(オラクル)。空でなければ、長さはオラクルの最短の距離と同じ。
- [ ] **Step 3:** `allPaths(category, from, to, maxDepth, maxPaths)` の性質: どの結果も from から to への単純な経路で恒等射を含まない。長さは `maxDepth` 以下で、並びの順に減らない。重複がない。本数は `maxPaths` 以下。`maxPaths` より少なければ、集合はオラクルの全列挙と同じ。ちょうど `maxPaths` 本なら、返らなかったオラクルの経路のどれも、返った最長の経路より短くない。最初の経路(あれば)の長さは `shortestPath` の長さと同じ。
- [ ] **Step 4:** `Statistics` で、届く組の割合と、閉路、印のない自己射、印のある自己射でない射、平行な射、一覧にない端を含むカテゴリの割合を出し、`coverage` で、届く組と届かない組がどちらも 20% 以上、それぞれの形が 5% 以上出ることを確かめる。試行は 1 プロパティあたり 1000 回(jqwik の既定)。全体で 10 秒を超えるなら減らして理由を書く。
- [ ] **Step 5:** `JQWIK_SEED=20261130 ./gradlew :domain:test` が通り、出力の統計を報告に貼る。commit `test: 最短経路と全経路の性質を jqwik で確かめる`。

### Task 3: 追跡の性質

**Files:**
- Create: `domain/src/test/java/dev/catdoc/domain/TraceabilityServiceProperties.java`

- [ ] **Step 1:** オラクルを書く。元のカテゴリの文書ごとに、関手の `objectMapping` を順に引き、対応がなければそこで止める。
- [ ] **Step 2:** つながった列の性質: 行は元のカテゴリの文書ごとに1つで、順も同じ。各行の `mappedObjectIds` はオラクルと同じ。`complete` は `mappedObjectIds.size() == chain.size()` のときだけ。`functorIds` は列の関手の ID の順。
- [ ] **Step 3:** つながらない列の性質: 空の列、最初の関手の元が元のカテゴリでない列、途中の関手の先と次の元が合わない列は、どれも `IllegalArgumentException`。
- [ ] **Step 4:** `Statistics` で、完了する行と途中で切れる行の割合を出し、どちらも 10% 以上出ることを `coverage` で確かめる。`./gradlew :domain:test` が通る。commit `test: 追跡の性質を jqwik で確かめる`。

### Task 4: PIT を回し直す

**Files:**
- Modify: `domain/build.gradle.kts`、足りないテスト

- [ ] **Step 1:** domain の `pitest` に、api と同じく `jvmArgs` で `catdoc.pbt.seed`(`JQWIK_SEED` から)と `jqwik.database`(`build/jqwik-database-pitest`)を渡す。
- [ ] **Step 2:** `JQWIK_SEED=20261130 ./gradlew :domain:pitest --rerun` で測る。`TraversalService` と `TraceabilityService` の、前(27/28、10/10)と後の数を書き出す。生き残った変異を読み、意味のあるものはテストを足して殺す。等価な変異は理由を記録する。
- [ ] **Step 3:** 方針(測ったスコアから変異1つ分を引き、四捨五入した整数)で `mutationThreshold` を見直す。
- [ ] **Step 4:** commit `test: PIT を回し直し、経路と追跡の変異を確かめる`(変えるものがなければ、測った結果を報告に書くだけで commit しない)。

### Task 5: README と設計書

**Files:**
- Modify: `README.md`(「テスト」の「PBT」と「ミューテーション」)、`docs/design.md`(「テスト」があれば)

- [ ] **Step 1:** 「PBT」に、最短経路、全経路、追跡の性質と、オラクルと比べていること、生成器の形、届く組の割合(種 20261130 の値)、試行の回数を書く。コマンドの例に `:domain:test` を足す。
- [ ] **Step 2:** 「ミューテーション」の表と残した変異の表を、測り直した値と日付(2026-12-05)に直し、`TraversalService` と `TraceabilityService` の前と後を書く。
- [ ] **Step 3:** `./gradlew build` をもう一度通す。commit `docs: 経路と追跡の性質と、測り直したスコアを README に書く`。
