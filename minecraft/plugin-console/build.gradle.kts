// RebornConsole — plugin Paper qui relie la console du serveur au panel staff
// (docs/design/PANEL_V3.md §6).
//
// Même construction que plugin-guardian, sans paperweight : seule l'API publique
// de Paper est utilisée, jamais le code interne du serveur.
//
//   ./gradlew build   → build/libs/reborn-console-<version>.jar

plugins {
    java
}

group = "fr.reborn"
version = "1.0.0"
description = "Relie la console du serveur au panel staff Reborn."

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
    // Fournis par le serveur (Purpur 26.3) : rien n'est embarqué dans le jar.
    compileOnly("io.papermc.paper:paper-api:26.3.build.277-stable")
    compileOnly("org.apache.logging.log4j:log4j-core:2.26.0")

    testImplementation("io.papermc.paper:paper-api:26.3.build.277-stable")
    testImplementation("org.apache.logging.log4j:log4j-core:2.26.0")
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
