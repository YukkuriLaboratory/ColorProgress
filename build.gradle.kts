import me.modmuss50.mpp.ReleaseType.STABLE

plugins {
    alias(libs.plugins.fabric.loom)
    id("maven-publish")
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.mod.publish)
}

version = project.property("mod_version") as String
group = project.property("maven_group") as String

base {
    archivesName.set(project.property("archives_base_name") as String)
}

repositories {
    maven { url = uri("https://maven.shedaniel.me/") }
    maven { url = uri("https://maven.terraformersmc.com/releases/") }
    maven { url = uri("https://api.modrinth.com/maven") }
}

loom {
    splitEnvironmentSourceSets()

    mods {
        register("colorprogress") {
            sourceSet(sourceSets["main"])
            sourceSet(sourceSets["client"])
        }
    }
}

fabricApi {
    configureDataGeneration {
        client = true
    }
    configureTests {
        createSourceSet = true
        modId = "colorprogress-test"
        enableGameTests = true
        eula = true
    }
}

dependencies {
    minecraft(libs.minecraft)
    implementation(libs.fabric.loader)

    // Fabric API. This is technically optional, but you probably want it anyway.
    implementation(libs.fabric.api)
    implementation(libs.fabric.language.kotlin)
    api(libs.cloth.config) {
        exclude(group = "net.fabricmc.fabric-api")
    }
    implementation(libs.modmenu)

    // Unit test
    testImplementation(libs.fabric.loader.junit)

    // Client game test runtime only. These do not extend the normal client runtime.
    add("gametestRuntimeOnly", libs.iris)
    add("gametestRuntimeOnly", libs.sodium)

    // Dev-only runtime for runClient so the grayscale world renders out of the box.
    // Loom 1.17 registers no mod* configurations for unobfuscated MC 26.x; localRuntime
    // is dev-machine-only, never reaches the production jar metadata, and Loom still
    // loads mod jars placed on the runtime classpath into dev runs.
    add("localRuntime", libs.iris)
    add("localRuntime", libs.sodium)
}

loom.runs.named("datagen") {
    property(
        "colorprogress.shaderpackShadersDir",
        layout.projectDirectory.dir("docs/dev/b1/shaderpack/ColorProgress-B1/shaders").asFile.absolutePath,
    )
}

val clientGameTestRunDirectory = layout.buildDirectory.dir("run/clientGameTest")
val prepareGrayscaleShaderClientGameTest by tasks.registering(Copy::class) {
    val irisConfig = clientGameTestRunDirectory.map { it.file("config/iris.properties") }

    from("docs/dev/b1/shaderpack/ColorProgress-B1") {
        into("shaderpacks/ColorProgress-B1")
    }
    into(clientGameTestRunDirectory)
    outputs.file(irisConfig)

    doLast {
        val configFile = irisConfig.get().asFile
        configFile.parentFile.mkdirs()
        configFile.writeText(
            """
            shaderPack=ColorProgress-B1
            enableShaders=true
            enableDebugOptions=false
            disableUpdateMessage=true
            """.trimIndent() + "\n",
        )
    }
}

val runClientRunDirectory = layout.projectDirectory.dir("run")
val prepareGrayscaleShaderRunClient by tasks.registering {
    val shaderpacksDirectory = runClientRunDirectory.dir("shaderpacks/ColorProgress-B1")
    val irisConfig = runClientRunDirectory.file("config/iris.properties")

    inputs.dir("docs/dev/b1/shaderpack/ColorProgress-B1")
    outputs.dir(shaderpacksDirectory)
    outputs.file(irisConfig)

    doLast {
        copy {
            from("docs/dev/b1/shaderpack/ColorProgress-B1")
            into(shaderpacksDirectory)
        }
        // Mirrors IrisShaderPackConfig.merge: only seed iris.properties when no shader
        // pack has been chosen yet; a different user selection is left untouched.
        val configFile = irisConfig.asFile
        configFile.parentFile.mkdirs()
        val lines = configFile.takeIf { it.isFile }?.readText().orEmpty().lines().toMutableList()
        val currentPack = lines.firstOrNull { it.startsWith("shaderPack=") }?.substringAfter('=')?.trim()
        if (currentPack.isNullOrEmpty() || currentPack == "null") {
            fun setKey(key: String, value: String) {
                val index = lines.indexOfFirst { it.startsWith("$key=") }
                if (index >= 0) {
                    lines[index] = "$key=$value"
                } else {
                    lines.add("$key=$value")
                }
            }
            setKey("shaderPack", "ColorProgress-B1")
            setKey("enableShaders", "true")
            configFile.writeText(lines.joinToString("\n").trimEnd() + "\n")
        }
    }
}

tasks.named("runClientGameTest") {
    dependsOn(prepareGrayscaleShaderClientGameTest)
}

// Narrow the registered client game tests with -Pcolorprogress.clientTests=<A>,<B>.
// Each comma-separated name is matched as a substring of the fully qualified class
// name in the "fabric-client-gametest" entrypoint (so a simple name such as
// HeldMagentaGlassPaneClientGameTest, a prefix such as HeldMagenta or an FQCN works).
// Only the copy in build/resources/gametest is rewritten; src/gametest/resources stays
// untouched. When the property is absent, every test stays registered.
val clientTestFilter = providers.gradleProperty("colorprogress.clientTests").orElse("")
tasks.named<Copy>("processGametestResources") {
    // Part of the up-to-date key so a previous narrowing never leaks into the next run.
    inputs.property("colorprogressClientTests", clientTestFilter)
    val filter = clientTestFilter
    doLast {
        val tokens = filter.get().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return@doLast

        val modJson = destinationDir.resolve("fabric.mod.json")
        val text = modJson.readText()
        val entrypoint = Regex("""("fabric-client-gametest"\s*:\s*\[)([^\]]*)(\])""").find(text)
            ?: throw GradleException("fabric-client-gametest entrypoint not found in $modJson")
        val registered = Regex(""""([^"]+)"""").findAll(entrypoint.groupValues[2]).map { it.groupValues[1] }.toList()

        val unmatched = tokens.filter { token -> registered.none { it.contains(token) } }
        if (unmatched.isNotEmpty()) {
            throw GradleException(
                "-Pcolorprogress.clientTests matched no client game test for: ${unmatched.joinToString(", ")}\n" +
                    "Available tests:\n" + registered.joinToString("\n") { "  ${it.substringAfterLast('.')}" },
            )
        }

        val selected = registered.filter { entry -> tokens.any { entry.contains(it) } }
        val replacement = entrypoint.groupValues[1] +
            selected.joinToString(",") { "\n\t\t\t\"$it\"" } + "\n\t\t" + entrypoint.groupValues[3]
        modJson.writeText(text.replaceRange(entrypoint.range, replacement))
        logger.lifecycle("colorprogress.clientTests: ${selected.size}/${registered.size} client game tests selected")
    }
}

// Automated client game tests must run silently: route OpenAL Soft to its null
// backend via ALSOFT_CONF so no sound reaches the machine's audio device.
loom.runs.named("clientGameTest") {
    environmentVars.put(
        "ALSOFT_CONF",
        layout.projectDirectory.file("scripts/openal-muted.conf").asFile.absolutePath,
    )
}

tasks.named("runClient") {
    dependsOn(prepareGrayscaleShaderRunClient)
}

tasks.test {
    useJUnitPlatform()
}

kotlin.target.compilations.named("test") {
    associateWith(kotlin.target.compilations.getByName("client"))
}

tasks.processResources {
    inputs.property("version", project.version)

    // Bundle the B1 prototype shader pack into the jar so the client can deploy it
    // next to Iris at runtime. Copies whatever the source directory currently holds.
    from("docs/dev/b1/shaderpack/ColorProgress-B1") {
        into("assets/colorprogress/shaderpack")
    }

    filesMatching("fabric.mod.json") {
        expand(mapOf("version" to inputs.properties["version"]))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
    }
}

java {
    // Loom will automatically attach sourcesJar to a RemapSourcesJar task and to the "build" task
    // if it is present.
    // If you remove this line, sources will not be generated.
    withSourcesJar()

    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.jar {
    inputs.property("archivesName", project.base.archivesName)

    // MIT for the code, CC BY-SA 4.0 for the images (textures and the mod icon).
    from("LICENSE") {
        rename { "${it}_${inputs.properties["archivesName"]}" }
    }
    from("LICENSE-ASSETS") {
        rename { "${it}_${inputs.properties["archivesName"]}" }
    }
}

// configure the maven publication
publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            artifactId = project.property("archives_base_name") as String
            from(components["java"])
        }
    }

    // See https://docs.gradle.org/current/userguide/publishing_maven.html for information on how to set up publishing.
    repositories {
        // Add repositories to publish to here.
        // Notice: This block does NOT have the same function as the block in the top level.
        // The repositories here will be used for publishing your artifact, not for
        // retrieving dependencies.
    }
}

ktlint {
    version.set(libs.versions.ktlint.asProvider())
}

// Publish to Modrinth and CurseForge with `./gradlew publishMods` (run from CI on a `v*` tag, see
// .github/workflows/publish.yml). Project IDs and tokens come from environment variables.
// Locally, `-Pcolorprogress.publishDryRun=true` validates the configuration without uploading.
publishMods {
    // Minecraft 26.x is unobfuscated, so the plain jar task output is the distributable jar.
    file.set(tasks.jar.flatMap { it.archiveFile })
    additionalFiles.from(tasks.named<Jar>("sourcesJar").flatMap { it.archiveFile })
    changelog.set(providers.environmentVariable("CHANGELOG").orElse(""))
    type.set(STABLE)
    modLoaders.add("fabric")
    dryRun.set(providers.gradleProperty("colorprogress.publishDryRun").map { it.toBoolean() }.orElse(false))

    val minecraftVersion = libs.versions.minecraft.get()

    modrinth {
        projectId.set(providers.environmentVariable("MODRINTH_ID"))
        accessToken.set(providers.environmentVariable("MODRINTH_TOKEN"))
        minecraftVersions.add(minecraftVersion)
        requires("fabric-api", "fabric-language-kotlin", "cloth-config", "iris", "sodium")
        optional("modmenu")
    }
    curseforge {
        projectId.set(providers.environmentVariable("CURSEFORGE_ID"))
        accessToken.set(providers.environmentVariable("CURSEFORGE_TOKEN"))
        minecraftVersions.add(minecraftVersion)
        // CurseForge requires at least one supported environment to be declared.
        clientRequired.set(true)
        serverRequired.set(true)
        javaVersions.add(JavaVersion.VERSION_25)
        requires("fabric-api", "fabric-language-kotlin", "cloth-config", "irisshaders", "sodium")
        optional("modmenu")
    }
}
