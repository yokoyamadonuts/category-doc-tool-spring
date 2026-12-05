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
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // PBT の種。PBT_SEED があればその種で回し(CI)、なければ乱数の種で回す(手元)。失敗したときの種は出力に出る
    System.getenv("PBT_SEED")?.let { systemProperty("catdoc.pbt.seed", it) }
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
    // 変異を入れたクラスでテストを回す JVM(minion)にも、テストと同じ PBT の種を渡す
    jvmArgs = listOfNotNull(System.getenv("PBT_SEED")?.let { "-Dcatdoc.pbt.seed=$it" })
}
