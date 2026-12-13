plugins {
    alias(libs.plugins.kotlin.spring) apply false
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
}

allprojects {
    plugins.apply("org.jetbrains.kotlin.jvm")
    plugins.apply("org.jetbrains.kotlin.plugin.spring")
    plugins.apply("org.springframework.boot")
    plugins.apply("io.spring.dependency-management")
    // lets Arciphant mark the component test and test fixtures source sets as test sources in IntelliJ IDEA
    plugins.apply("idea")

    // compile and run with Java 25
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> { jvmToolchain(25) }
    }

    tasks.named("bootJar") { enabled = false }
    tasks.named("jar") { enabled = true }
}

tasks.named("compileKotlin") {
    dependsOn("validatePackageStructure")
}
