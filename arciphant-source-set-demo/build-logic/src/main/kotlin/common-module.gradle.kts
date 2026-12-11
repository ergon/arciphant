plugins {
    id("module")
}

tasks.named("bootJar") { enabled = false }
tasks.named("jar") { enabled = true }

dependencies {
    "implementation"(lib("spring-context"))
    "implementation"(lib("jackson-module-kotlin"))

    "testFixturesImplementation"(lib("jackson-module-kotlin"))
    "testFixturesImplementation"(lib("junit-jupiter-api"))
    "testFixturesImplementation"(lib("assertj-core"))
    "testFixturesImplementation"(lib("mockito-kotlin"))
    "testFixturesImplementation"(lib("spring-boot-starter-test"))

    "testRuntimeOnly"(lib("junit-jupiter-engine"))
    "testRuntimeOnly"(lib("junit-platform-launcher"))
    // webflux is required to use WebTestClient
    "testRuntimeOnly"(lib("spring-boot-starter-webflux"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
