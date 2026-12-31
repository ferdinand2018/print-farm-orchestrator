plugins {
    `java-library`
    jacoco
    alias(libs.plugins.springboot)
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

springBoot {
    buildInfo()
}

val swaggerGenerator by configurations.creating

dependencies {
    api(platform(libs.boot.bom))
    annotationProcessor(platform(libs.boot.bom))

    api(libs.bundles.http)
    api(libs.jacksonXml)
    api(libs.jacksonTime)
    swaggerGenerator(libs.generator) { isTransitive = false }

    api(libs.jpa)
    api(libs.flyway)
    runtimeOnly(libs.flywayPostgres)
    runtimeOnly(libs.postgres)
    api(libs.cassandra)
    api(libs.cassandraMigration) { isTransitive = false }
    api(libs.kafka)
    api(libs.valkey)
    implementation(variantOf(libs.ehcache) { classifier("jakarta") }) { isTransitive = false }
    implementation(libs.cacheApi)

    api(libs.bundles.resilience)
    implementation(libs.bucket4j)
    api(libs.featureSdk)
    implementation(libs.flagd)
    api(libs.bundles.monitoring)
    runtimeOnly(libs.prometheus)

    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.binding)
    implementation(libs.mapstruct)
    annotationProcessor(libs.mapstructProcessor)
    annotationProcessor(libs.bootProcessor)

    testImplementation(libs.bundles.test)
    testRuntimeOnly(libs.launcher)
}

// Each contract owns its output tree. No generated file is committed under src/.
val generateSwaggers by tasks.registering {
    group = "openapi"
    description = "Generate Spring interfaces and DTOs for all API contracts"
}

val clientContracts = listOf("catalog", "printer")

(listOf("orders", "fleet", "telemetry") + clientContracts).forEach { contract ->
    val input = layout.projectDirectory.file("src/main/resources/swagger/$contract.yml")
    val output = layout.buildDirectory.dir("generated/openapi/$contract")
    val generate = tasks.register<JavaExec>("generate${contract.replaceFirstChar { it.uppercase() }}Api") {
        group = "openapi"
        description = "Generate types for $contract.yml"
        classpath = swaggerGenerator
        mainClass.set("org.openapitools.codegen.OpenAPIGenerator")
        inputs.file(input)
        outputs.dir(output)
        val pkg = "io.printfarm.api.$contract"
        val clientOptions = if (contract in clientContracts) {
            ",requestMappingMode=none,useSpringController=false,useResponseEntity=false," +
                "additionalModelTypeAnnotations=@com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)"
        } else {
            ""
        }
        args("generate", "-g", "spring", "-i", input.asFile, "-o", output.get().asFile,
            "--api-package", pkg, "--model-package", "$pkg.model",
            "--global-property", "apis,models,apiTests=false,modelTests=false,apiDocs=false,modelDocs=false",
            "--additional-properties", "interfaceOnly=true,useTags=true,useSpringBoot3=true,skipDefaultInterface=true," +
                "openApiNullable=false,hideGenerationTimestamp=true,useBeanValidation=true,dateLibrary=java8$clientOptions")
        doFirst { output.get().asFile.deleteRecursively() }

        // The Spring templates also emit wildcard imports in generated interfaces and models.
        doLast {
            val candidates = mapOf(
                "java.util" to listOf("ArrayList", "HashMap", "HashSet", "List", "Map", "Objects", "Set", "UUID"),
                "jakarta.validation.constraints" to listOf(
                    "DecimalMax", "DecimalMin", "Email", "Max", "Min", "NotBlank", "NotEmpty", "NotNull", "Pattern", "Size"
                ),
                "org.springframework.web.bind.annotation" to listOf(
                    "PathVariable", "RequestBody", "RequestHeader", "RequestMapping", "RequestMethod",
                    "RequestParam", "RequestPart", "ResponseStatus", "RestController"
                )
            )
            output.get().asFile.walkTopDown().filter { it.extension == "java" }.forEach { file ->
                val lines = file.readLines()
                val body = lines.filterNot { it.startsWith("import ") }.joinToString("\n")
                val types = Regex("[A-Z][A-Za-z0-9]+").findAll(body).map { it.value }.toSet()
                val seen = mutableSetOf<String>()
                val imports = lines.flatMap { line ->
                    if (line.startsWith("import ") && line.endsWith(".*;")) {
                        val name = line.removePrefix("import ").removeSuffix(".*;")
                        candidates.getValue(name).filter { it in types }.map { "import $name.$it;" }
                    } else listOf(line)
                }.filter { !it.startsWith("import ") || seen.add(it) }
                file.writeText(imports.joinToString("\n", postfix = "\n"))
            }
        }
    }

    generateSwaggers { dependsOn(generate) }

    sourceSets.main { java.srcDir(output.map { it.dir("src/main/java") }) }
}

tasks.compileJava { dependsOn(generateSwaggers) }

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
}

tasks.bootJar { archiveFileName.set("print-farm-orchestrator.jar") }

tasks.test {
    useJUnitPlatform()
    mustRunAfter(tasks.assemble)
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
    classDirectories.setFrom(sourceSets.main.get().output.asFileTree.matching {
        exclude("io/printfarm/api/**")
    })
}
