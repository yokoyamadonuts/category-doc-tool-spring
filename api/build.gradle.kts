plugins {
	java
	id("org.springframework.boot") version "4.1.2"
	id("io.spring.dependency-management") version "1.1.7"
	id("info.solidsoft.pitest") version "1.19.0"
}

group = "dev.catdoc"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation(project(":domain"))
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.flywaydb:flyway-mysql")
	implementation("tools.jackson.dataformat:jackson-dataformat-yaml")
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-api:3.1.1")
	runtimeOnly("com.mysql:mysql-connector-j")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-mysql")
	testImplementation(testFixtures(project(":domain")))
	testImplementation("net.jqwik:jqwik:1.10.2")
	testImplementation("net.jqwik:jqwik-spring:0.12.0")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val verifierDir = rootProject.file("catdoc-verified")
val verifierExe = verifierDir.resolve("build/bin/catdoc-verify")

val buildVerifier by tasks.registering(Exec::class) {
	group = "build"
	description = "Builds the catdoc-verify executable from the catdoc-verified submodule."
	workingDir = verifierDir
	commandLine("scripts/build-exe.sh")
	// build-exe.sh は CATDOC_COMMIT があるとそのまま使い、-dirty も付けない。環境から継がず、いつも git から求める
	environment.remove("CATDOC_COMMIT")
	inputs.files(
		fileTree(verifierDir) {
			include("*.lean", "CatdocVerified/**/*.lean")
		},
		verifierDir.resolve("lakefile.lean"),
		verifierDir.resolve("lean-toolchain"),
	).withPropertyName("verifierSources").withPathSensitivity(PathSensitivity.RELATIVE)
	outputs.file(verifierExe)
	// 入力が同じでも pin や dirty が変わると --commit が変わる。lake は差分ビルドなので、毎回走らせても安い
	outputs.upToDateWhen { false }
}

tasks.withType<Test> {
	useJUnitPlatform()
	dependsOn(buildVerifier)
	systemProperty("catdoc.verifier.path", verifierExe.absolutePath)
	systemProperty("openapi.spec", rootProject.file("openapi/openapi.yaml").absolutePath)
	systemProperty("examples.dir", rootProject.file("examples").absolutePath)
	// jqwik の種。JQWIK_SEED があればその種で回し(CI)、なければ乱数の種で回す(手元)。失敗したときの種は出力に出る
	System.getenv("JQWIK_SEED")?.let { systemProperty("catdoc.pbt.seed", it) }
	// 失敗した試行の記録は、作業の木を汚さないよう build の下に置く
	systemProperty("jqwik.database", layout.buildDirectory.file("jqwik-database").get().asFile.absolutePath)
}

// ミューテーションテスト。時間がかかるので build には入れず、./gradlew pitest で回す。
// 変異を入れたクラスでテストを回す JVM(minion)にも、Test と同じシステムプロパティを渡す
pitest {
	pitestVersion = "1.30.2"
	junit5PluginVersion = "1.2.3"
	targetClasses = setOf(
		"dev.catdoc.api.application.*",
		"dev.catdoc.api.infrastructure.verifier.*",
		"dev.catdoc.api.infrastructure.persistence.*",
	)
	// アプリケーションの層は web の結合テストからも通るので、テストは api のすべてから選ぶ
	targetTests = setOf("dev.catdoc.api.*")
	threads = 4
	// 時間切れの後に作り直した minion は、Spring の文脈と MySQL のコンテナを起動し直す。その分を待たないと、殺せる変異まで時間切れになる
	timeoutConstInMillis = 20000
	outputFormats = setOf("HTML", "XML")
	timestampedReports = false
	// 測ったスコアから変異1つ分の余裕を引いた値(方針は README の「テスト」)。PIT はスコアを四捨五入して整数にしてから比べるので、整数で指定する。これを下回ると pitest が失敗する
	mutationThreshold = 97
	// プラグインが足す JUnit Platform の launcher は 1.x で、JUnit 6 のエンジンと合わない。テストの実行時の 6.x を使う
	addJUnitPlatformLauncher = false
	jvmArgs = listOfNotNull(
		"-Dcatdoc.verifier.path=${verifierExe.absolutePath}",
		"-Dopenapi.spec=${rootProject.file("openapi/openapi.yaml").absolutePath}",
		"-Dexamples.dir=${rootProject.file("examples").absolutePath}",
		"-Djqwik.database=${layout.buildDirectory.file("jqwik-database-pitest").get().asFile.absolutePath}",
		System.getenv("JQWIK_SEED")?.let { "-Dcatdoc.pbt.seed=$it" },
	)
}

tasks.named("pitest") {
	dependsOn(buildVerifier)
}
