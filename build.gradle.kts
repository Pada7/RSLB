plugins {
    id("java-library")
    id("com.gradleup.shadow") version "9.6.1"
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.23"
    id("xyz.jpenilla.run-paper") version "3.0.2"
}

version = "2.1-geyser.2"

repositories {
    maven("https://repo.opencollab.dev/maven-releases/") {
        content { includeGroup("org.geysermc.cumulus") }
    }
    maven("https://repo.opencollab.dev/maven-snapshots/") {
        content {
            includeGroup("org.geysermc.floodgate")
            includeGroup("org.geysermc.geyser")
            includeGroup("org.geysermc.event")
        }
    }
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.dmulloy2.net/repository/public/")
}

dependencies {
    val floodgateApi = "org.geysermc.floodgate:api:2.2.5-SNAPSHOT"
    val geyserCommon = "org.geysermc.geyser:common:2.2.1-SNAPSHOT"
    for (module in listOf(floodgateApi, geyserCommon)) {
        compileOnly(module) { isTransitive = false }
        testImplementation(module) { isTransitive = false }
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testImplementation("org.mockito:mockito-core:5.20.0")
    testRuntimeOnly("org.geysermc.cumulus:cumulus:1.1.2") { isTransitive = false }
    testRuntimeOnly("org.geysermc.event:events:1.1-SNAPSHOT") { isTransitive = false }
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    paperweight.paperDevBundle("26.3.build.+")

    compileOnly("org.jetbrains:annotations:26.1.0")
    compileOnly("org.projectlombok:lombok:1.18.46")
    annotationProcessor("org.projectlombok:lombok:1.18.46")

    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("com.mysql:mysql-connector-j:9.7.0")
    implementation("com.h2database:h2:2.4.240")
    implementation("org.spongepowered:configurate-yaml:4.2.0")
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    implementation("com.google.code.gson:gson:2.14.0")
    implementation("com.mojang:brigadier:1.3.11")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    test { useJUnitPlatform() }
    shadowJar {
        archiveBaseName = "RSLB"

        mergeServiceFiles()

        val relocate = listOf(
            "com.zaxxer.hikari" to "com.rserene.chosen.server.libs.hikari",
            "com.mysql" to "com.rserene.chosen.server.libs.mysql",
            "org.h2" to "com.rserene.chosen.server.libs.h2",
            "org.spongepowered.configurate" to "com.rserene.chosen.server.libs.configurate",
            "okhttp3" to "com.rserene.chosen.server.libs.okhttp",
            "okio" to "com.rserene.chosen.server.libs.okio",
            "org.objectweb.asm" to "com.rserene.chosen.server.libs.asm",
            "com.google.gson" to "com.rserene.chosen.server.libs.gson"
        )
        relocate.forEach { (from, to) -> relocate(from, to) }

        exclude("META-INF/maven/**")
        exclude("META-INF/versions/**")
        exclude("module-info.class")
        exclude("META-INF/*.kotlin_module")
        exclude("META-INF/kotlin-stdlib.kotlin_module")
        exclude("META-INF/okhttp3.kotlin_module")
    }

    build {
        dependsOn(shadowJar)
    }

    runServer {
        minecraftVersion("26.3")
        jvmArgs("-Xms2G", "-Xmx2G")
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
}
