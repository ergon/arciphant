plugins {
    id("spring-component")
}

dependencies {
    implementation(lib("spring-boot-starter-webmvc"))
    testFixturesImplementation(lib("spring-boot-starter-webmvc"))
    testFixturesImplementation(lib("spring-boot-starter-webmvc-test"))
}
