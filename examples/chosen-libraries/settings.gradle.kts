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

    val moduleTemplate = template()
        .createComponent(name = "db")
        .createComponent(name = "events")

    // with 'optIn', a library is only wired into the modules that name it
    val persistence = library(name = "persistence", optIn = true)
        .createComponent(name = "db")
    val messaging = library(name = "messaging", optIn = true)
        .createComponent(name = "events")

    module(name = "orders", template = moduleTemplate).usesLibraries(persistence, messaging)
    // the 'events' component of 'reporting' does not see the code of 'messaging'
    module(name = "reporting", template = moduleTemplate).usesLibraries(persistence)
}
