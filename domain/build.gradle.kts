plugins {
    `java-library`
    `java-test-fixtures`
    id("info.solidsoft.pitest") version "1.19.0"
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testFixturesApi("net.jqwik:jqwik:1.10.2")
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testImplementation("net.jqwik:jqwik:1.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // PBT の種。PBT_SEED があればその種で回し(CI)、なければ乱数の種で回す(手元)。失敗したときの種は出力に出る
    // jqwik を外すまでは、CI が渡す JQWIK_SEED も読む
    (System.getenv("PBT_SEED") ?: System.getenv("JQWIK_SEED"))?.let { systemProperty("catdoc.pbt.seed", it) }
    // 失敗した試行の記録は、作業の木を汚さないよう build の下に置く
    systemProperty("jqwik.database", layout.buildDirectory.file("jqwik-database").get().asFile.absolutePath)
}

// ミューテーションテスト。時間がかかるので build には入れず、./gradlew pitest で回す
pitest {
    pitestVersion = "1.30.2"
    junit5PluginVersion = "1.2.3"
    targetClasses = setOf("dev.catdoc.domain.*")
    threads = 4
    outputFormats = setOf("HTML", "XML")
    timestampedReports = false
    // 測ったスコアから変異1つ分の余裕を引いた値(方針は README の「テスト」)。PIT はスコアを四捨五入して整数にしてから比べるので、整数で指定する。これを下回ると pitest が失敗する
    mutationThreshold = 96
    // api と同じく、プラグインに launcher を足させず、テストの実行時の launcher(JUnit 6)を使う
    addJUnitPlatformLauncher = false
}
