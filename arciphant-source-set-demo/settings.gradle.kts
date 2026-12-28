pluginManagement {
    repositories {
        gradlePluginPortal()
    }
    includeBuild("./build-logic")
    includeBuild("../arciphant-gradle-plugin")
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

    val commonModuleTemplate = template()
        .createComponent(name = "api", exposed = true) // the module's public contract, usable from other modules
        .createComponent(name = "domain", apiDependencies = setOf("api"))
        .createComponent(name = "db", plugin = "jooq-component", dependencies = setOf("domain"))
        .createComponent(name = "webApi", plugin = "spring-web-component")
        .createComponent(name = "web", plugin = "spring-web-component", dependencies = setOf("webApi", "domain"))

    val moduleWithFilestoreTemplate = template(extends = commonModuleTemplate)
        .createComponent(name = "filestore", plugin = "minio-component", dependencies = setOf("domain"))

    library(name = "shared", template = moduleWithFilestoreTemplate)

    module(name = "course", template = commonModuleTemplate)
    module(name = "exam", template = commonModuleTemplate)
    module(name = "certificate", template = moduleWithFilestoreTemplate)
        .createComponent(name = "certificateAuthorityAdapter", dependencies = setOf("domain"))
    module(name = "accounting", template = moduleWithFilestoreTemplate)
        .createComponent(name = "paymentProviderAdapter", dependencies = setOf("domain"))
        .extendComponent(name = "web", dependencies = setOf("paymentProviderAdapter"))

    bundle(name = "online-learning-platform")

    packageStructureValidation {
        val basePackage = "ch.ergon.arciphant.example"
        basePackageName(basePackage)
        mapComponentNamesToPackageFragments("paymentProviderAdapter" to "ppa")
        mapComponentNamesToPackageFragments("certificateAuthorityAdapter" to "caa")
        mapProjectPathsToAbsolutePackages(":online-learning-platform" to basePackage)
    }
}
