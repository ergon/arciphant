plugins {
    id("common-module")
}

dependencies {
    // the exam domain uses the course module's public API
    "domainApi"(arciphant.component(module = "course", component = "api"))
}
