plugins {
    base
    alias(libs.plugins.springboot) apply false
}

allprojects {
    group = "io.printfarm"
    version = "2.1.0"
}

tasks.wrapper {
    gradleVersion = "8.14.3"
    distributionSha256Sum = "bd71102213493060956ec229d946beee57158dbd89d0e62b91bca0fa2c5f3531"
}

val cleanEverything = tasks.clean

cleanEverything {
    dependsOn(":app:clean", ":component-tests:clean")
}

subprojects {
    tasks.configureEach {
        if (name != "clean") {
            mustRunAfter(cleanEverything)
        }
    }
}

val fullBuild by tasks.registering {
    group = "build"
    description = "Clean both modules, assemble the executable, run unit and component tests"
    dependsOn(cleanEverything, ":app:assemble", ":app:test", ":component-tests:test")
}

tasks.assemble {
    dependsOn(":app:assemble")
}

tasks.check {
    dependsOn(":app:test", ":component-tests:test")
}

tasks.build {
    dependsOn(fullBuild)
}
