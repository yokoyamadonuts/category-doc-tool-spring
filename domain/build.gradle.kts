plugins {
    `java-library`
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
}

// ミューテーションテスト。時間がかかるので build には入れず、./gradlew pitest で回す
pitest {
    pitestVersion = "1.30.2"
    junit5PluginVersion = "1.2.3"
    targetClasses = setOf("dev.catdoc.domain.*")
    threads = 4
    outputFormats = setOf("HTML", "XML")
    timestampedReports = false
    // 測ったスコアを整数に切り下げた値。これを下回ると pitest が失敗する
    mutationThreshold = 97
    // api と同じく、プラグインに launcher を足させず、テストの実行時の launcher(JUnit 6)を使う
    addJUnitPlatformLauncher = false
}
