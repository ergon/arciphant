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
    module(name = "orders")
        .createComponent(name = "api", plugin = "java-library", exposed = true) // other modules may depend on 'api'
        // hidden by default: only components of 'orders' may depend on 'domain'
        .createComponent(name = "domain", plugin = "java-library", apiDependencies = setOf("api"))

    module(name = "billing")
        .createComponent(name = "application", plugin = "java-library")
}
