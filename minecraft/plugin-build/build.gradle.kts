// RebornBuild : le créatif permanent du serveur build.
//
//   ./gradlew build   → build/libs/reborn-build-<version>.jar

plugins {
    java
}

group = "fr.reborn"
version = "1.0.0"
description = "Garde les joueurs en créatif sur le serveur build."

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
}

dependencies {
    // Fourni par le serveur (Purpur 26.3) : rien n'est embarqué dans le jar.
    compileOnly("io.papermc.paper:paper-api:26.3.build.277-stable")

    testImplementation("io.papermc.paper:paper-api:26.3.build.277-stable")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    withType<JavaCompile> {
        options.release.set(25)
        options.encoding = "UTF-8"
    }

    processResources {
        val valeurs = mapOf("version" to project.version.toString())
        inputs.properties(valeurs)
        filesMatching("plugin.yml") { expand(valeurs) }
    }

    test {
        useJUnitPlatform()
    }
}
