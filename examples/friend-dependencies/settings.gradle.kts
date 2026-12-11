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
    // friend dependencies are only supported in the source set layout
    sourceSetComponentLayout()

    module(name = "billing")
        .createComponent(name = "domain")
        // 'application' gets an implementation dependency on 'domain' and may access its Kotlin 'internal' declarations
        // (its test source set as well)
        .createComponent(name = "application", friendDependencies = setOf("domain"))
}
