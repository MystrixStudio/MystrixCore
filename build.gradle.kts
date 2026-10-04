import java.io.File
import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
	id("net.fabricmc.fabric-loom-remap")
	`maven-publish`
	id("org.jetbrains.kotlin.jvm") version "2.4.20"
}


version = providers.gradleProperty("mystrixcore_version").orElse(providers.gradleProperty("version")).get()
group = "com.mystrixcore"

repositories {
    maven("https://maven.wispforest.io/releases")
	// Add repositories to retrieve artifacts from in here.
	// You should only use this when depending on other mods because
	// Loom adds the essential maven repositories to download Minecraft and libraries from automatically.
	// See https://docs.gradle.org/current/userguide/declaring_repositories.html
	// for more information about repositories.
}

loom {
	splitEnvironmentSourceSets()

	mods {
		register("mystrixcore") {
			sourceSet(sourceSets.main.get())
			sourceSet(sourceSets.getByName("client"))
		}
	}
}

fabricApi {
	configureDataGeneration {
		client = true
	}
}

dependencies {
	// To change the versions see the gradle.properties file
	minecraft("com.mojang:minecraft:${providers.gradleProperty("minecraft_version").get()}")
    mappings(loom.officialMojangMappings())
	modImplementation("net.fabricmc:fabric-loader:${providers.gradleProperty("loader_version").get()}")

	// Fabric API. This is technically optional, but you probably want it anyway.
	modImplementation("net.fabricmc.fabric-api:fabric-api:${providers.gradleProperty("fabric_api_version").get()}")
    modImplementation("net.fabricmc:fabric-language-kotlin:${providers.gradleProperty("fabric_kotlin_version").get()}")
    modImplementation("io.wispforest:owo-lib:${providers.gradleProperty("owo_version").get()}")
    include("io.wispforest:owo-lib:${providers.gradleProperty("owo_version").get()}")
}

tasks.processResources {
	val version = version
	inputs.property("version", version)

	filesMatching("fabric.mod.json") {
		expand("version" to version)
	}
}

tasks.withType<JavaCompile>().configureEach {
	options.release = 21
}

kotlin {
	compilerOptions {
		jvmTarget = JvmTarget.JVM_21
	}
}

java {
	// Loom will automatically attach sourcesJar to a RemapSourcesJar task and to the "build" task
	// if it is present.
	// If you remove this line, sources will not be generated.
	withSourcesJar()

	sourceCompatibility = JavaVersion.VERSION_21
	targetCompatibility = JavaVersion.VERSION_21
}

tasks.jar {
	val projectName = project.name
	inputs.property("projectName", projectName)

	from("LICENSE") {
		rename { "${it}_$projectName" }
	}
}

// configure the maven publication
publishing {
	publications {
		register<MavenPublication>("mavenJava") {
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

// -----------------------------------------------------------------------------
// Physical server/client distribution split
// -----------------------------------------------------------------------------
// Keep Loom's remapped universal artifact for project development, but publish explicit runtime
// companions so a dedicated server never needs to carry HUD/client-only classes.
val coreDistDir = layout.buildDirectory.dir("generated/mystrixcore-dist")
val coreServerDescriptor = coreDistDir.map { it.file("server/fabric.mod.json") }
val coreClientDescriptor = coreDistDir.map { it.file("client/fabric.mod.json") }

val generateCoreDistDescriptors by tasks.registering {
    outputs.files(coreServerDescriptor, coreClientDescriptor)
    doLast {
        val versionString = project.version.toString()
        val owoVersion = providers.gradleProperty("owo_version").get()
        val serverFile = coreServerDescriptor.get().asFile
        val clientFile = coreClientDescriptor.get().asFile
        serverFile.parentFile.mkdirs()
        clientFile.parentFile.mkdirs()

        serverFile.writeText(
            """
            {
              "schemaVersion": 1,
              "id": "mystrixcore",
              "version": "$versionString",
              "name": "MystrixCore - Server",
              "description": "Dedicated-server Mystrix core scheduler, scoped timers and shared authoritative services.",
              "authors": ["MystrixStudio"],
              "license": "All-Rights-Reserved",
              "environment": "server",
              "entrypoints": {
                "main": [{ "value": "com.mystrixcore.MystrixCore", "adapter": "kotlin" }]
              },
              "depends": {
                "fabricloader": ">=0.19.3",
                "minecraft": "~1.21.1",
                "java": ">=21",
                "fabric-api": "*",
                "fabric-language-kotlin": "*"
              },
              "suggests": {
                "mystrixassets": ">=1.0.0"
              }
            }
            """.trimIndent()
        )
        clientFile.writeText(
            """
            {
              "schemaVersion": 1,
              "id": "mystrixcore",
              "version": "$versionString",
              "name": "MystrixCore - Client",
              "description": "Client companion for MystrixCore HUD/timer presentation and synchronized shared state.",
              "authors": ["MystrixStudio"],
              "license": "All-Rights-Reserved",
              "environment": "client",
              "entrypoints": {
                "main": [{ "value": "com.mystrixcore.MystrixCore", "adapter": "kotlin" }],
                "client": [{ "value": "com.mystrixcore.client.MystrixCoreClient", "adapter": "kotlin" }]
              },
              "mixins": [{ "config": "mystrixcore.client.mixins.json", "environment": "client" }],
              "depends": {
                "fabricloader": ">=0.19.3",
                "minecraft": "~1.21.1",
                "java": ">=21",
                "fabric-api": "*",
                "fabric-language-kotlin": "*",
                "owo": ">=0.12.15"
              },
              "suggests": {
                "mystrixassets": ">=1.0.0",
                "veil": ">=4.1.4"
              },
              "jars": [
                { "file": "META-INF/jars/owo-lib-$owoVersion.jar" }
              ]
            }
            """.trimIndent()
        )
    }
}

val coreRemapJar = tasks.named<org.gradle.api.tasks.bundling.AbstractArchiveTask>("remapJar") {
    archiveClassifier.set("universal-dev")
}

val serverJar by tasks.registering(Jar::class) {
    group = "build"
    description = "Builds MystrixCore dedicated-server artifact without client HUD/classes."
    dependsOn(coreRemapJar, generateCoreDistDescriptors)
    archiveClassifier.set("server")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(provider { zipTree(coreRemapJar.get().archiveFile.get().asFile) }) {
        exclude("fabric.mod.json")
        exclude("com/mystrixcore/client/**")
        exclude("mystrixcore.client.mixins.json")
        exclude("assets/**")
        exclude("META-INF/jars/**")
    }
    from(coreServerDescriptor) { into("") }
}

val clientJar by tasks.registering(Jar::class) {
    group = "build"
    description = "Builds MystrixCore client companion with HUD/timer presentation."
    dependsOn(coreRemapJar, generateCoreDistDescriptors)
    archiveClassifier.set("client")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(provider { zipTree(coreRemapJar.get().archiveFile.get().asFile) }) {
        exclude("fabric.mod.json")
    }
    from(coreClientDescriptor) { into("") }
}

val verifyCoreArtifacts by tasks.registering {
    group = "verification"
    dependsOn(serverJar, clientJar)
    doLast {
        fun entries(jar: File): Set<String> = ZipFile(jar).use { zip ->
            zip.entries().asSequence().map { it.name }.toSet()
        }
        fun textEntry(jar: File, name: String): String = ZipFile(jar).use { zip ->
            val entry = zip.getEntry(name) ?: error("Missing $name in ${jar.name}")
            zip.getInputStream(entry).bufferedReader().readText()
        }
        val server = serverJar.get().archiveFile.get().asFile
        val client = clientJar.get().archiveFile.get().asFile
        val serverEntries = entries(server)
        val clientEntries = entries(client)
        check(serverEntries.none { it.startsWith("com/mystrixcore/client/") }) {
            "MystrixCore server artifact contains client classes"
        }
        check(serverEntries.none { it == "mystrixcore.client.mixins.json" }) {
            "MystrixCore server artifact contains client mixins"
        }
        check(clientEntries.any { it.endsWith("MystrixCoreClient.class") }) {
            "MystrixCore client artifact is missing its client entrypoint"
        }
        check(clientEntries.any { it.endsWith("HudLayoutEditorScreen.class") }) {
            "MystrixCore client artifact is missing HUD editor"
        }
        check(clientEntries.any { it.endsWith("MissionNoticeHud.class") }) {
            "MystrixCore client artifact is missing Mission Notice widget"
        }
        check(clientEntries.any { it.endsWith("MinecraftControlPolicyClient.class") }) {
            "MystrixCore client artifact is missing Minecraft control policy"
        }
        check(clientEntries.any { it.startsWith("META-INF/jars/") && it.contains("owo-lib") }) {
            "MystrixCore client artifact is missing bundled owo-lib"
        }
        check(serverEntries.none { it.startsWith("META-INF/jars/") }) {
            "MystrixCore server artifact must not bundle client libraries"
        }
        check(textEntry(server, "fabric.mod.json").contains("\"environment\": \"server\"")) {
            "MystrixCore server descriptor environment mismatch"
        }
        check(textEntry(client, "fabric.mod.json").contains("\"environment\": \"client\"")) {
            "MystrixCore client descriptor environment mismatch"
        }
    }
}

tasks.named("build") {
    dependsOn(serverJar, clientJar, verifyCoreArtifacts)
}
