import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.process.CommandLineArgumentProvider

plugins {
	java
	checkstyle
	jacoco
	id("org.springframework.boot") version "4.2.1"
	id("io.spring.dependency-management") version "1.1.7"
    id("com.diffplug.spotless") version "8.12.0"
}

group = "io.github.zagetsus"
version = "1.0.0-SNAPSHOT"

// CVE-2026-159126: remove override when managed by Spring Boot.
extra["commons-lang3.version"] = "3.22.0"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

checkstyle {
	toolVersion = "14.3.0"
	configFile = file("config/checkstyle/checkstyle.xml")
	isIgnoreFailures = false
	maxWarnings = 0
}

spotless {
    java {
        target("src/main/java/**/*.java", "src/test/java/**/*.java")

        palantirJavaFormat("2.103.0")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

repositories {
	mavenCentral()
}

val mockitoAgent = configurations.create("mockitoAgent") {
	isCanBeConsumed = false
	isCanBeResolved = true
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")

	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-data-redis")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry") {
        exclude(group = "io.micrometer", module = "micrometer-registry-otlp")
    }

	implementation("org.springdoc:springdoc-openapi-starter-webmvc-scalar:3.3.1")

    implementation("org.springframework.boot:spring-boot-starter-kafka")

	runtimeOnly("org.postgresql:postgresql")
	runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation("io.opentelemetry:opentelemetry-sdk-testing")
	testImplementation("com.tngtech.archunit:archunit:1.5.1")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-kafka-test")
    testImplementation("org.testcontainers:testcontainers-kafka")

	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	mockitoAgent("org.mockito:mockito-core") {
		isTransitive = false
	}
}

abstract class MockitoAgentProvider : CommandLineArgumentProvider {

	@get:Classpath
	abstract val agentJar: ConfigurableFileCollection

	override fun asArguments(): Iterable<String> =
		listOf("-javaagent:${agentJar.singleFile.absolutePath}")
}

tasks.withType<Test>().configureEach {
	useJUnitPlatform()

	jvmArgumentProviders.add(
		objects.newInstance<MockitoAgentProvider>().apply {
			agentJar.from(mockitoAgent)
		}
	)
}

jacoco {
    toolVersion = "0.8.16"
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        html.required.set(true)
        xml.required.set(true)
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestReport)
}

tasks.register("lint") {
    group = "verification"
    description = "Runs Java code quality and formatting checks."

    dependsOn(
        "checkstyleMain",
        "checkstyleTest",
        "spotlessCheck"
    )
}

tasks.register("format") {
    group = "formatting"
    description = "Formats Java source files."
    dependsOn("spotlessApply")
}
