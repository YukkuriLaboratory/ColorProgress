plugins {
    alias(libs.plugins.fabric.loom)
    id("maven-publish")
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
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

    from("LICENSE") {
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
