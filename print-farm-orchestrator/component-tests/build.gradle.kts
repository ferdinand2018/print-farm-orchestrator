import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    java
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

dependencies {
    testImplementation(platform(libs.boot.bom))
    testImplementation(project(":app"))
    testImplementation(libs.junitJupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.awaitility)
    testImplementation(libs.bundles.containers)
    testImplementation(libs.wiremock)
    testRuntimeOnly(libs.postgres)
    testRuntimeOnly(libs.launcher)
}

evaluationDependsOn(":app")

val applicationJar = project(":app").tasks.named<Jar>("bootJar").flatMap { it.archiveFile }

tasks.test {
    description = "Run the packaged application against isolated data and real infrastructure"
    useJUnitPlatform()
    mustRunAfter(":app:test")
    inputs.file(applicationJar)
    outputs.upToDateWhen { false }
    maxParallelForks = 1
    jvmArgs("-XX:ActiveProcessorCount=3")
    systemProperty("junit.jupiter.execution.parallel.enabled", "false")
    systemProperty("component.logs", layout.buildDirectory.dir("component-logs").get().asFile.absolutePath)
    doFirst {
        systemProperty("component.jar", applicationJar.get().asFile.absolutePath)
    }
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = TestExceptionFormat.FULL
    }
}
