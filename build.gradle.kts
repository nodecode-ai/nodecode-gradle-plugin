import org.gradle.plugin.compatibility.compatibility

plugins {
    `java-gradle-plugin`
    id("com.gradle.plugin-publish") version "2.2.1"
}

group = "ai.nodecode"
version = "0.1.0"

repositories {
    mavenCentral()
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    withSourcesJar()
    withJavadocJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.withType<Javadoc>().configureEach {
    options.encoding = "UTF-8"
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:none", "-quiet")
}

dependencies {
    implementation("ai.nodecode:nodecode-java:0.1.0")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

gradlePlugin {
    website.set("https://nodecode.ai/docs/cyber")
    vcsUrl.set("https://github.com/nodecode-ai/nodecode-gradle-plugin")

    plugins {
        create("nodecodeCyber") {
            id = "ai.nodecode.cyber"
            displayName = "Nodecode Cyber v1 Security and Code Review Plugin"
            description = "Zero Data Retention AI security review, code auditing, and Cyber v1 SDK integration for JVM projects using Nodecode (ai.nodecode:nodecode-java)."
            tags.set(listOf("ai", "security", "code-review", "sast", "llm", "nodecode", "cyber"))
            implementationClass = "ai.nodecode.gradle.NodecodePlugin"
            compatibility {
                features {
                    configurationCache = true
                }
            }
        }
    }
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("Nodecode Cyber v1 Gradle Plugin")
            description.set("Zero Data Retention AI security review, code auditing, and Cyber v1 SDK integration for JVM projects.")
            url.set("https://nodecode.ai/docs/cyber")
            organization {
                name.set("Foresight Labs")
                url.set("https://nodecode.ai/")
            }
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/license/mit")
                }
            }
            developers {
                developer {
                    id.set("foresightlabs")
                    name.set("Foresight Labs")
                    email.set("hi+ops@nodecode.ai")
                    organization.set("Foresight Labs")
                    organizationUrl.set("https://nodecode.ai/")
                }
            }
            scm {
                url.set("https://github.com/nodecode-ai/nodecode-gradle-plugin")
                connection.set("scm:git:https://github.com/nodecode-ai/nodecode-gradle-plugin.git")
                developerConnection.set("scm:git:ssh://git@github.com:nodecode-ai/nodecode-gradle-plugin.git")
            }
        }
    }
}
