plugins {
    id("common-module")
}

dependencies {
    // the exam domain uses the course module's public API
    "domainApi"(arciphantComponent(module = "course", component = "api"))
}
