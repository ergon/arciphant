pluginManagement {
    repositories {
        gradlePluginPortal()
    }
    includeBuild("../../arciphant-gradle-plugin")
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

plugins {
    id("ch.ergon.arciphant")
}

arciphant {
    sourceSetComponentLayout()

    // the Gradle path stays ':orders', only the directory of the project differs
    module(name = "orders", projectDir = "services/orders-service")
        .createComponent(name = "api")
        .createComponent(name = "domain", apiDependencies = setOf("api"))
}
