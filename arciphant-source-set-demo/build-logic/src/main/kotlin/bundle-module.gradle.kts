plugins {
    id("module")
}

dependencies {
    implementation(lib("spring-boot-starter"))

    // the test fixtures of the bundled modules are provided by Arciphant, the test framework is not
    "testImplementation"(lib("junit-jupiter-api"))
    "testImplementation"(lib("assertj-core"))
    "testRuntimeOnly"(lib("junit-jupiter-engine"))
    "testRuntimeOnly"(lib("junit-platform-launcher"))
}

tasks.named("jar") { enabled = false }
tasks.named("bootJar") { enabled = true }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
