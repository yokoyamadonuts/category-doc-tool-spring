# 検証を catdoc-verify に任せる 実装計画(計画 2)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Java の `VerificationService` をやめ、Lean で書いて正しさを証明した検証器 `catdoc-verify` を API から呼ぶ。取り込む YAML に恒等射の印と合成の表を足し、保存し、検証に渡す。

**Architecture:** `catdoc-verified` を git submodule として取り込み、Docker の多段ビルドで実行ファイル `catdoc-verify` を作って API のイメージに入れる。`application` に `Verifier` の口を置き、`infrastructure` の `CatdocVerifier` が `ProjectGraph` を JSON にして `catdoc-verify` の標準入力に渡し、標準出力の `VerificationReport` を読む。`domain` から検証を消し、モデルに恒等射の印と合成の表を足す。

**Tech Stack:** Java 25、Spring Boot 4.1.2、Jackson 3、Flyway、MySQL 9.7、Testcontainers、React 19、Playwright、`catdoc-verified`(Lean 4 v4.36.0、elan)。

**Spec:** `catdoc-verified/docs/2026-11-29-catdoc-lean-verification-design.md`(Task 1 で入れる submodule の中。改訂 1 を先に読む)。`catdoc-verify` の約束は `catdoc-verified/README.md` の「`catdoc-verify` の約束」。

## Global Constraints

- `catdoc-verified` は git submodule として `catdoc-verified/` に置き、commit `f6d06f9a2ef2fcc690477e9d83af662ee8da64d2` に固定する。
- 検証の判定と誤りの文言は `catdoc-verify` が決める。Java の側では判定を足さず、文言を書き換えず、項目を並べ替えず、落とさない。
- `warnings` はいつも空の配列。API の `VerificationReport` の形(`valid`、`categories`、`functors`、`naturalTransformations`、項目の `id`、`name`、`valid`、`errors`、`warnings`)は変えない。
- `catdoc-verify` への入力は `catdoc-verified/README.md` の入力の形に合わせる。カテゴリは `id`、`name`、`objects`(`[{id}]`)、`morphisms`(`[{id,name,source,target,identity}]`)、`compositions`(`[{first,then,result}]`)。関手と自然変換は今の YAML と同じ欄。
- 標準入出力は UTF-8 と明示する。標準入力は書き終えたら必ず閉じる。
- `catdoc-verify` の終了コードが 0 でない、標準出力が空、`{"error":...}` が返る、タイムアウトのどれかなら、検証の失敗として扱い、HTTP 500 の Problem Details を返す。
- `domain` は依存のない純粋な Java のままにする。
- `openapi/openapi.yaml` を正本にする。先に仕様を書き、契約テストで実装と比べる。
- 取り込みは構造だけを確かめる(ADR 0007)。合成の表の参照の誤り、重複した行、恒等射の印の誤りは取り込みで弾かず、検証で見せる。
- API の実行用イメージは glibc のもの(`eclipse-temurin:25-jre`)。`catdoc-verify` は glibc に動的にリンクしていて、Alpine では動かない。

## この計画で決めたこと

| 項目 | 決めたこと | 理由 |
|---|---|---|
| 恒等射 | `Morphism` に `identity` を足す。`isIdentity()` はこの印を返す。始点と終点が同じ射を恒等射とみなすのをやめる | 合成の表がある圏では、恒等射でない自己射を区別する必要がある |
| 経路探索 | `TraversalService` は印のついた恒等射だけをたどらない。印のない自己射はたどる候補になるが、同じ文書を2度通らない規則で経路には入らない | 結果は今の例のデータでは変わらない |
| 合成の表 | `Category` に `compositions` を足す。`Composition(first, then, result)` は「`first` の後に `then`」の合成が `result` | `catdoc-verify` の入力と同じ |
| 合成の表の保存 | 表 `compositions` の主キーは `(project_id, category_id, position)` | 同じ組の行が2つあっても取り込めるように。重複は検証が `duplicateComposition` として示す |
| 取り込みで弾くもの | 合成の表の行に `first`、`then`、`result` のどれかがない、または空 | 保存できない |
| 実行ファイルの場所 | 設定 `catdoc.verifier.path`。イメージでは `/app/bin/catdoc-verify`、テストでは `catdoc-verified/build/bin/catdoc-verify` | |
| タイムアウト | 設定 `catdoc.verifier.timeout`、既定 10 秒。超えたらプロセスを止めて失敗にする | 大きな圏では時間が急に伸びる(`catdoc-verified` の README の「時間」) |
| 検証の失敗 | `VerifierFailedException` を HTTP 500 の Problem Details にし、`detail` に理由を入れる。`openapi.yaml` の `verifyProject` に `500` を足す | 検証の結果ではないことを、画面と API の利用者に区別できるようにする |
| 版の照合 | テストで `catdoc-verify --commit` が submodule の commit と同じかを確かめる。`.git` がない(Docker の中)ときは飛ばす | 証明した版と動く版が同じことを、取り込む側でも確かめる |
| 例のデータ | `catdoc-verified/cases/dev-project/NOTES.md` と `cases/math-docs/NOTES.md` の足し方をそのまま `examples/` に入れる。dev-project は新しい射 `infra-auth-uses-db-via-user` を足す。math-docs は合成先の射を5つ足す | ユーザーが決めた |
| 古いテスト | `VerificationServiceTest` は消す。同じ趣旨のことは `catdoc-verified` が証明している。API の結合テストで、主な文言が画面まで届くことだけを確かめる | |

## Review Focus

1. **`catdoc-verify` が返らない、または異常終了する**: API は 10 秒で止めて 500 の Problem Details を返し、スレッドもプロセスも残さない。Task 4 の偽の実行ファイルを使うテスト。
2. **日本語の ID と `∘`、`→`、`η`**: 入力から誤りの文言まで化けない。Task 4 の日本語の ID のテストと Task 6 の結合テスト。
3. **同時に来た検証**: 8 本の同時の要求が、それぞれ正しい結果を返す。Task 4 の並列のテスト。
4. **合成の表の重複した行**: 取り込みで弾かれず、保存と読み込みで順も含めて残り、検証が `duplicateComposition` を返す。Task 3 の保存のテストと Task 6 の結合テスト。
5. **`identity` を書かない古い YAML**: 取り込みは通り(既定 `false`)、検証は `missingIdentity` を返す。e2e の「恒等射の欠けたプロジェクト」がそのまま通ることで確かめる(Task 7)。

---

## ファイルの構成

```
.gitmodules                                         新規。catdoc-verified
catdoc-verified/                                    submodule
domain/src/main/java/dev/catdoc/domain/
  Morphism.java                                     identity を足す
  Category.java                                     compositions を足す
  Composition.java                                  新規
  VerificationService.java, VerificationResult.java 削除
domain/src/test/java/dev/catdoc/domain/
  ModelTest.java, TraversalServiceTest.java, DevProjectExample.java, DevProjectAcceptanceTest.java  直す
  VerificationServiceTest.java                      削除
api/src/main/java/dev/catdoc/api/
  application/Verifier.java                         新規。口
  application/VerificationReport.java               新規。AnalysisService の中の型をここへ
  application/VerifierFailedException.java          新規
  application/AnalysisService.java                  Verifier を使う
  application/importing/MorphismDefinition.java     identity
  application/importing/CategoryDefinition.java     compositions
  application/importing/CompositionDefinition.java  新規
  application/importing/ProjectAssembler.java       合成の表の必須の欄
  infrastructure/verifier/CatdocVerifier.java       新規。ProcessBuilder で呼ぶ
  infrastructure/verifier/VerifierInput.java        新規。入力の JSON の形
  infrastructure/verifier/VerifierProperties.java   新規。path と timeout
  infrastructure/persistence/JdbcProjectRepository.java  is_identity と compositions
  web/ApiExceptionHandler.java                      VerifierFailedException を 500 に
  web/ProjectResponses.java                         新しい VerificationReport から作る
api/src/main/resources/
  application.properties                            catdoc.verifier.*
  db/migration/V3__add_identity_and_compositions.sql 新規
api/src/test/java/dev/catdoc/api/
  infrastructure/verifier/CatdocVerifierTest.java   新規
  infrastructure/verifier/VerifierVersionTest.java  新規
  infrastructure/verifier/fake/                     新規。偽の実行ファイル(シェルスクリプト)
  …既存のテストを直す
api/build.gradle.kts                                テストに catdoc.verifier.path を渡し、実行ファイルを作るタスクに依存させる
api/Dockerfile                                      catdoc-verify を作る段と、glibc の実行用イメージ
.dockerignore                                       catdoc-verified/.lake と catdoc-verified/build を除く
compose.yaml                                        build-arg CATDOC_COMMIT
openapi/openapi.yaml                                verifyProject に 500
web/src/api/schema.d.ts                             作り直す
examples/dev-project/category.yaml, examples/math-docs/category.yaml  恒等射の印、合成先の射、合成の表
e2e/tests/screens.spec.ts                           合成の欠けの e2e を足す
docs/adr/0010-verify-with-catdoc-verify.md          新規
docs/adr/0011-glibc-runtime-image.md                新規
docs/adr/README.md, 0001, 0005, 0007                直す
docs/design.md, README.md                           直す
.github/workflows/ci.yml                            新規
```

---

### Task 1: submodule と実行ファイルのビルド

**Files:**
- Create: `.gitmodules`, `catdoc-verified/`(submodule)
- Modify: `api/build.gradle.kts`, `.gitignore`(要れば)

**Interfaces:**
- Produces: `catdoc-verified/build/bin/catdoc-verify`(`catdoc-verified/scripts/build-exe.sh` が作る)。Gradle のタスク `:api:buildVerifier`。`:api:test` はこれに依存し、システムプロパティ `catdoc.verifier.path` に実行ファイルの絶対パスを渡す。

- [ ] **Step 1:** `git submodule add https://github.com/yokoyamadonuts/catdoc-verified.git catdoc-verified` を走らせ、`git -C catdoc-verified checkout f6d06f9a2ef2fcc690477e9d83af662ee8da64d2` で固定する。
- [ ] **Step 2:** `api/build.gradle.kts` に `buildVerifier`(`Exec`、作業ディレクトリ `catdoc-verified`、コマンド `scripts/build-exe.sh`、入力は `catdoc-verified` の `*.lean` と `lakefile.lean`、出力は `build/bin/catdoc-verify`)を足し、`tasks.test` を `dependsOn(buildVerifier)` にして、`systemProperty("catdoc.verifier.path", ...)` を渡す。
- [ ] **Step 3:** `./gradlew :api:buildVerifier` で実行ファイルができ、`catdoc-verified/build/bin/catdoc-verify --commit` が `f6d06f9a2ef2fcc690477e9d83af662ee8da64d2` を出すことを確かめる。
- [ ] **Step 4:** commit `chore: catdoc-verified を submodule として取り込む`。

### Task 2: モデルに恒等射の印と合成の表を足し、Java の検証を消す

**Files:**
- Create: `domain/.../Composition.java`
- Modify: `domain/.../Morphism.java`, `domain/.../Category.java`, `domain/src/test/.../ModelTest.java`, `TraversalServiceTest.java`, `DevProjectExample.java`, `DevProjectAcceptanceTest.java`
- Delete: `domain/.../VerificationService.java`, `VerificationResult.java`, `domain/src/test/.../VerificationServiceTest.java`

**Interfaces:**
- Produces:
  - `record Composition(String first, String then, String result)`(3つとも空でない)
  - `record Morphism(String id, String name, String source, String target, boolean identity, Map<String, Object> metadata)`。`isIdentity()` は `identity` を返す。`Morphism.of(id, name, source, target)` は `identity = false`。`Morphism.identity(objectId)` は `identity = true`
  - `record Category(String id, String name, List<CategoryObject> objects, List<Morphism> morphisms, List<Composition> compositions)`。`compositions` は `List.copyOf`。今の4引数の呼び出しのために、`compositions` を空にする4引数のコンストラクタを置く

- [ ] **Step 1:** `ModelTest` に次のテストを書く: `始点と終点が同じでも印がなければ恒等射ではない`(`Morphism.of("e","e","a","a").isIdentity()` が `false`)、`Morphism.identity は印のついた恒等射を作る`、`Category は合成の表を写して持つ`(渡したリストを変えても中身が変わらない)、`Composition は空の欄を拒む`。
- [ ] **Step 2:** `TraversalServiceTest` に `印のない自己射があっても最短経路は変わらない` を足す(a→a の印なしの自己射と a→b の射で、`shortestPath(a, b)` が `[a→b]`)。
- [ ] **Step 3:** `./gradlew :domain:test` が失敗することを確かめる。
- [ ] **Step 4:** `Composition`、`Morphism`、`Category` を直す。`DevProjectExample` の恒等射を `Morphism.identity(...)` 相当(`identity = true`)にし、infrastructure の合成先の射 `infra-auth-uses-db-via-user` と合成の表を足す(Task 5 の例のデータと同じ)。
- [ ] **Step 5:** `VerificationService`、`VerificationResult`、`VerificationServiceTest` を消す。`DevProjectAcceptanceTest` から検証の部分を消し、経路と追跡の表の部分を残す。
- [ ] **Step 6:** `./gradlew :domain:test` が通ることを確かめる。
- [ ] **Step 7:** commit `refactor: 恒等射を印で表し、合成の表を持ち、Java の検証を消す`。

### Task 3: 取り込みと保存

**Files:**
- Create: `api/.../importing/CompositionDefinition.java`, `api/src/main/resources/db/migration/V3__add_identity_and_compositions.sql`
- Modify: `MorphismDefinition.java`, `CategoryDefinition.java`, `ProjectAssembler.java`, `JdbcProjectRepository.java`, それぞれのテスト(`CategoryYamlParserTest`, `ProjectAssemblerTest`, `JdbcProjectRepositoryTest`)

**Interfaces:**
- Consumes: `Composition`, `Morphism.identity`, `Category.compositions`(Task 2)
- Produces:
  - `record CompositionDefinition(String first, String then, String result)`
  - `MorphismDefinition` に `Boolean identity`(`null` は `false`)
  - `CategoryDefinition` に `List<CompositionDefinition> compositions`(`null` は空)
  - V3: `ALTER TABLE morphisms ADD COLUMN is_identity BOOLEAN NOT NULL DEFAULT FALSE`。`CREATE TABLE compositions (project_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, category_id VARCHAR(200) NOT NULL, first_id VARCHAR(200) NOT NULL, then_id VARCHAR(200) NOT NULL, result_id VARCHAR(200) NOT NULL, position INT NOT NULL, PRIMARY KEY (project_id, category_id, position), CONSTRAINT fk_compositions_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin`

- [ ] **Step 1:** テストを書く。
  - `CategoryYamlParserTest`: `identity と compositions を読む`(`identity: true` と `compositions: [{first: f, then: g, result: h}]` の YAML)、`identity を書かなければ false`。
  - `ProjectAssemblerTest`: `合成の表の行の欄が欠けると 422`(`then` のない行で `categories[0].compositions[0]: 'then' is required`)、`合成の表の参照の誤りと重複した行は取り込める`。
  - `JdbcProjectRepositoryTest`: `恒等射の印と合成の表を、重複した行と順も含めて保存して読み戻す`(同じ `first`、`then` の行を2つ含む)。
- [ ] **Step 2:** `./gradlew :api:test --tests '*CategoryYamlParserTest' --tests '*ProjectAssemblerTest' --tests '*JdbcProjectRepositoryTest'` が失敗することを確かめる。
- [ ] **Step 3:** 定義、`ProjectAssembler`、V3、`JdbcProjectRepository` の保存と読み込みを直す。合成の表は `position` の順に読み、カテゴリごとに `Category.compositions` に入れる。
- [ ] **Step 4:** 同じテストが通ることを確かめる。
- [ ] **Step 5:** commit `feat: 恒等射の印と合成の表を取り込んで保存する`。

### Task 4: `catdoc-verify` を呼ぶ口と実装

**Files:**
- Create: `api/.../application/Verifier.java`, `VerificationReport.java`, `VerifierFailedException.java`, `api/.../infrastructure/verifier/CatdocVerifier.java`, `VerifierInput.java`, `VerifierProperties.java`, `api/src/test/.../infrastructure/verifier/CatdocVerifierTest.java`, `VerifierVersionTest.java`, `api/src/test/resources/fake-verifier/`(`hang.sh`, `crash.sh`, `error.sh`, `empty.sh`)
- Modify: `api/src/main/resources/application.properties`

**Interfaces:**
- Consumes: `ProjectGraph`(既存)、`Category.compositions`、`Morphism.identity`
- Produces:
  ```java
  public interface Verifier { VerificationReport verify(ProjectGraph graph); }
  public record VerificationReport(boolean valid, List<Entry> categories, List<Entry> functors,
          List<Entry> naturalTransformations) {
      public record Entry(String id, String name, boolean valid, List<String> errors, List<String> warnings) {}
  }
  public class VerifierFailedException extends RuntimeException { VerifierFailedException(String message) }
  @ConfigurationProperties("catdoc.verifier") record VerifierProperties(Path path, Duration timeout)  // timeout の既定 10s
  ```
  `CatdocVerifier` は `VerifierInput.from(graph)` を Jackson の `JsonMapper` で書き、`ProcessBuilder(path)` を起動し、標準入力に UTF-8 で書いて閉じ、標準出力を UTF-8 で最後まで読む(標準エラーは捨てずにログへ)。`timeout` を超えたら `destroyForcibly` して失敗にする。標準出力が `error` のキーを持つ JSON なら、その値を理由に失敗にする。

- [ ] **Step 1:** `CatdocVerifierTest` に、本物の実行ファイル(`catdoc.verifier.path`)を使う次のテストを書く。
  - `正しいカテゴリは valid`(対象 a、恒等射 `id-a`)。
  - `恒等射の欠けを文言どおりに返す`: 誤りが `Object 'a' lacks an identity morphism (id: a → a)`。
  - `合成の欠けを文言どおりに返す`: 対象 a、b、c と射 f: a→b、g: b→c と3つの恒等射で、誤りが `Missing composition: g∘f (a → c)`。
  - `日本語の ID が化けない`: 対象 `要件-認証` の恒等射の欠けで、文言に `要件-認証` がそのまま入る。
  - `重複した合成の行を返す`: 誤りに `Composition g∘f is defined more than once` を含む。
  - `8 本同時に呼んでも、どれも単独の結果と同じ`。
- [ ] **Step 2:** 偽の実行ファイルを使う次のテストを書く(`VerifierProperties` に偽のパスを渡す)。
  - `返らなければタイムアウトで失敗し、プロセスを残さない`(`hang.sh` は `sleep 60`。timeout 1 秒。例外の型と、終わったあとに子プロセスがないこと)。
  - `終了コードが 0 でなければ失敗`(`crash.sh`)、`{"error":...} なら理由つきで失敗`(`error.sh`)、`標準出力が空なら失敗`(`empty.sh`)。
- [ ] **Step 3:** `VerifierVersionTest` に `catdoc-verify --commit が submodule の commit と同じ` を書く(`git -C catdoc-verified rev-parse HEAD` と比べる。`catdoc-verified/.git` がなければ `Assumptions.assumeTrue` で飛ばす)。
- [ ] **Step 4:** `./gradlew :api:test --tests '*verifier*'` が失敗することを確かめる。
- [ ] **Step 5:** 口と実装を書く。`application.properties` に `catdoc.verifier.path=${CATDOC_VERIFIER_PATH:/app/bin/catdoc-verify}` と `catdoc.verifier.timeout=10s` を書く。
- [ ] **Step 6:** 同じテストが通ることを確かめる。
- [ ] **Step 7:** commit `feat: 検証を catdoc-verify に任せる口と実装`。

### Task 5: API、画面、例のデータ

**Files:**
- Modify: `openapi/openapi.yaml`, `api/.../application/AnalysisService.java`, `api/.../web/ProjectResponses.java`, `api/.../web/ApiExceptionHandler.java`, `api/.../web/AnalysisController.java`(要れば), `web/src/api/schema.d.ts`, `examples/dev-project/category.yaml`, `examples/math-docs/category.yaml`, `api/src/test/.../ProjectApiIntegrationTest.java`

**Interfaces:**
- Consumes: `Verifier`, `VerificationReport`, `VerifierFailedException`(Task 4)
- Produces: `GET /api/projects/{projectId}/verification` は今と同じ形。検証の失敗は 500 の Problem Details(`title` は `Verification failed`、`detail` は理由)。`MorphismView.identity` は `Morphism.identity` から作る。

- [ ] **Step 1:** `openapi.yaml` の `verifyProject` に `'500': $ref: '#/components/responses/InternalError'`(なければ Problem Details の応答を足す)を足し、`cd web && npm run gen:api` で型を作り直す。
- [ ] **Step 2:** 例のデータを直す。`catdoc-verified/cases/dev-project/NOTES.md` と `cases/math-docs/NOTES.md` の YAML を、そのまま `examples/*/category.yaml` に入れる。恒等射の射には `identity: true` を足し、`metadata.isIdentity` は残す。合成先の射は NOTES の順(恒等射の前)に足す。math-docs の `forgetful-alg` の `morphismMapping` に5つを足す。
- [ ] **Step 3:** `ProjectApiIntegrationTest` を直して足す。
  - `dev-project と math-docs は、すべての項目が valid`(今の dev-project のテストを、2つの例とすべての項目に広げる)。
  - `合成の表の重複した行と恒等射の欠けを、API の結果まで文言どおりに返す`(小さな YAML を zip にして取り込み、`errors` を文字列で比べる)。
  - `検証が失敗したら 500 の Problem Details`(`Verifier` を `@MockitoBean` で差し替え、`VerifierFailedException("boom")` を投げる)。
- [ ] **Step 4:** `./gradlew :api:test --tests '*ProjectApiIntegrationTest'` が失敗することを確かめる。
- [ ] **Step 5:** `AnalysisService` を `Verifier` で書き直す(取り込んだグラフを読み、`verifier.verify(graph)` を返す)。`ProjectResponses` の `VerificationReport` を新しい型から1対1に作る。`ApiExceptionHandler` に `VerifierFailedException` → 500 を足す。`MorphismView.identity` を印から作る。
- [ ] **Step 6:** `./gradlew build` が通ることを確かめる(契約テストを含む)。`cd web && npm run lint && npm run typecheck && npm test` も通る。
- [ ] **Step 7:** commit `feat: API の検証を catdoc-verify の結果にし、例のデータを新しい規則に合わせる`。

### Task 6: Docker

**Files:**
- Modify: `api/Dockerfile`, `.dockerignore`, `compose.yaml`

**Interfaces:**
- Produces: API のイメージに `/app/bin/catdoc-verify`。`compose.yaml` の api の build-arg `CATDOC_COMMIT: ${CATDOC_COMMIT:-unknown}`。

- [ ] **Step 1:** `api/Dockerfile` の先頭に段 `verifier` を足す: `FROM debian:bookworm`、`curl`、`git`、`ca-certificates`、`clang` を入れ、elan で `catdoc-verified/lean-toolchain` の版を入れ、`COPY catdoc-verified /src/catdoc-verified`、`ARG CATDOC_COMMIT`、`RUN CATDOC_COMMIT=$CATDOC_COMMIT scripts/build-exe.sh`。
- [ ] **Step 2:** 実行用の段を `FROM eclipse-temurin:25-jre` にし、`addgroup`/`adduser` を Ubuntu の `groupadd`/`useradd` に直し、`COPY --from=verifier /src/catdoc-verified/build/bin/catdoc-verify /app/bin/catdoc-verify` を足す。
- [ ] **Step 3:** `.dockerignore` に `catdoc-verified/.lake`、`catdoc-verified/build`、`catdoc-verified/bridge` を足す。
- [ ] **Step 4:** `compose.yaml` の api に `args: { CATDOC_COMMIT: "${CATDOC_COMMIT:-unknown}" }` を足す。
- [ ] **Step 5:** `CATDOC_COMMIT=$(git -C catdoc-verified rev-parse HEAD) docker compose up -d --build` で立ち上がり、`docker compose exec api /app/bin/catdoc-verify --commit` が submodule の commit を出し、例の取り込みと `GET .../verification` が `valid: true` を返すことを確かめる。
- [ ] **Step 6:** commit `build: API のイメージで catdoc-verify を作って入れ、実行用を glibc のイメージにする`。

### Task 7: E2E と README の画像

**Files:**
- Modify: `e2e/tests/screens.spec.ts`, `docs/images/*.png`(作り直す)

- [ ] **Step 1:** `screens.spec.ts` に `合成の欠けたプロジェクトは、検証で文言どおりの誤りを出す` を足す(対象 a、b、c、射 f、g、恒等射3つ、合成の表なしの YAML。`Missing composition: g∘f (a → c)` と `誤りが 1 件あります` が出る)。
- [ ] **Step 2:** 立ち上げた docker compose を相手に、`cd e2e && npm test` を走らせ、新しいテストが通り、既存の「恒等射の欠けたプロジェクト」と「検証の結果を出す」もそのまま通ることを確かめる。
- [ ] **Step 3:** `cd e2e && npm run screenshots` で README の画像を作り直す。
- [ ] **Step 4:** commit `test: 合成の欠けの E2E を足し、README の画像を作り直す`。

### Task 8: 文書と CI

**Files:**
- Create: `docs/adr/0010-verify-with-catdoc-verify.md`, `docs/adr/0011-glibc-runtime-image.md`, `.github/workflows/ci.yml`
- Modify: `docs/adr/README.md`, `docs/adr/0001-java-25-lts.md`, `docs/adr/0005-path-search-in-domain.md`, `docs/adr/0007-import-checks-structure-only.md`, `docs/design.md`, `README.md`

- [ ] **Step 1:** ADR 0010 を書く(状況 / 決定 / 理由 / 結果 / 採らなかった案)。決定: 検証を、Lean で正しさを証明した `catdoc-verify` に任せ、submodule の commit で版を固定する。採らなかった案: 共有ライブラリと FFM(配布版の Lean のランタイムが Linux の共有ライブラリに入らない)、Java の実装を残して突き合わせる(実装と証明の整合を保証できない)。
- [ ] **Step 2:** ADR 0011 を書く。決定: 実行用イメージを `eclipse-temurin:25-jre` にする。理由: `catdoc-verify` が glibc に動的にリンクしている。採らなかった案: Alpine に glibc の互換層を入れる。
- [ ] **Step 3:** ADR 0001 の実行用イメージの記述、0005 の「検証と追跡の表も同じく、保存せず毎回ドメインで計算する」、0007 の公理の違反の一覧(恒等射の印、合成の表を足し、判定は `catdoc-verify` がすることを書く)を直す。`docs/adr/README.md` に 0010 と 0011 を足す。
- [ ] **Step 4:** `docs/design.md` の「範囲」「構成」「コードの層」「検証と経路」「DB」「テスト」を直す。`README.md` の「できること」の検証の行、「文書の書き方」(`identity` と `compositions` の例)、「動かし方」(`git clone --recurse-submodules`、`CATDOC_COMMIT`)、「構成」の `domain/` の行、「テスト」の表、「既存版との違い」を直す。
- [ ] **Step 5:** `.github/workflows/ci.yml` を書く。job `build`(`ubuntu-24.04`、`actions/checkout@v4` に `submodules: true`、elan を入れて `catdoc-verified/scripts/build-exe.sh`、Java 25、`./gradlew build`)、job `web`(Node 26、`cd web && npm ci && npm run lint && npm run typecheck && npm test`)、job `e2e`(`CATDOC_COMMIT` を渡して docker compose を立ち上げ、`cd e2e && npm ci && npx playwright install --with-deps chromium && npm test`)。
- [ ] **Step 6:** YAML として読めることを確かめ、`./gradlew build` と web のテストをもう一度通す。
- [ ] **Step 7:** commit `docs: 検証を catdoc-verify に任せたことを ADR と設計書と README に書き、CI を足す`。push はユーザーに確かめてから。
