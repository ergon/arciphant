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
        .createComponent(name = "api", plugin = "java-library")
        // hidden: only components of 'orders' may depend on 'domain'
        .createComponent(name = "domain", plugin = "java-library", apiDependencies = setOf("api"), exposed = false)

    module(name = "billing")
        .createComponent(name = "application", plugin = "java-library")
}
