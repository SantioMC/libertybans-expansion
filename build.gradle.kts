plugins {
    id("java")
}

group = "me.santio.lbpapi"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.extendedclip.com/releases/")
    maven("https://mvn-repo.arim.space/affero-gpl3/")
    maven("https://mvn-repo.arim.space/lesser-gpl3/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.2.build.112-stable")
    compileOnly("me.clip:placeholderapi:2.11.6")
    compileOnly("space.arim.libertybans:bans-api:1.1.4")
    compileOnly("space.arim.omnibus:omnibus:1.1.0-RC2")
}

this@Project.java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.jar {
    archiveBaseName = "Expansion-LibertyBans"
    archiveVersion = project.version.toString()
}
