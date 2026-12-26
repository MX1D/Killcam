plugins {
    kotlin("jvm") version "2.5.0"
    id("com.gradleup.shadow") version "9.6.1"
}

group = "net.mx1d"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc-repo"
    }
}

val paperVersion = "26.3.build.278-stable"

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperVersion")

    testImplementation(kotlin("test-junit5"))
    testImplementation("io.papermc.paper:paper-api:$paperVersion")
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(25)
}

tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveClassifier.set("")
    from("LICENSE")
    relocate("kotlin", "net.mx1d.killcam.libs.kotlin")
    exclude("META-INF/maven/**", "META-INF/versions/**", "META-INF/*.kotlin_module", "org/jetbrains/annotations/**", "org/intellij/**")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    val props = mapOf("version" to version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("paper-plugin.yml") {
        expand(props)
    }
}
