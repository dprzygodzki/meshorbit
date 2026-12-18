import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType

plugins {
    java
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "pl.a4code.jetbrains"
version = providers.gradleProperty("pluginVersion").get()

base {
    archivesName = "meshorbit"
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

val localIdePath = providers.gradleProperty("localIdePath")
val platformVersion = providers.gradleProperty("platformVersion")
val verificationVersion = providers.gradleProperty("verificationVersion")

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        if (localIdePath.isPresent) {
            local(localIdePath.get())
            if (file(localIdePath.get()).resolve("plugins/jcef-plugin").isDirectory) {
                bundledPlugin("com.intellij.modules.jcef")
            }
        } else {
            intellijIdea(platformVersion.get())
        }
        pluginVerifier()
    }
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "261"
            untilBuild = "263.*"
        }
    }
    pluginVerification {
        ides {
            if (localIdePath.isPresent) {
                local(file(localIdePath.get()))
            } else {
                val versions = verificationVersion.map(::listOf).getOrElse(listOf("2026.1", "2026.2", "2026.3"))
                for (version in versions) {
                    create(IntelliJPlatformType.IntellijIdea, version)
                }
            }
        }
    }
}

val viewerDirectory = layout.projectDirectory.dir("viewer")
val viewerDistribution = viewerDirectory.dir("dist")
val npm = if (System.getProperty("os.name").startsWith("Windows")) listOf("cmd", "/d", "/c", "npm") else listOf("npm")

val installViewerDependencies by tasks.registering(Exec::class) {
    workingDir = viewerDirectory.asFile
    commandLine(npm + listOf("ci", "--no-audit", "--no-fund"))
    inputs.files(viewerDirectory.file("package.json"), viewerDirectory.file("package-lock.json"))
    outputs.dir(viewerDirectory.dir("node_modules"))
}

val bundleViewer by tasks.registering(Exec::class) {
    dependsOn(installViewerDependencies)
    workingDir = viewerDirectory.asFile
    commandLine(npm + listOf("run", "build"))
    inputs.files(fileTree(viewerDirectory) {
        exclude("dist/**", "node_modules/**", "test/**", "tests/**")
    })
    outputs.dir(viewerDistribution)
}

tasks.processResources {
    dependsOn(bundleViewer)
    from("LICENSE") {
        into("META-INF")
    }
    from(viewerDistribution) {
        into("viewer")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
}

tasks.test {
    useJUnitPlatform()
}
