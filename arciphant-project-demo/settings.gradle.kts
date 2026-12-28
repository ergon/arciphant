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
    id("spring-component") apply false // solely used to ensure plugin resolution mechanism for prebuilt plugins in 'build-logic' is triggered.
}

arciphant {
    val commonModuleTemplate = template()
        .createComponent(name = "api", plugin = "spring-component", exposed = true)
        .createComponent(name = "domain", plugin = "spring-component", apiDependencies = setOf("api"))
        .createComponent(name = "db", plugin = "jooq-component", dependencies = setOf("domain"))
        .createComponent(name = "web-api", plugin = "spring-web-component")
        .createComponent(name = "web", plugin = "spring-web-component", dependencies = setOf("web-api", "domain"))

    val moduleWithFilestoreTemplate = template(extends = commonModuleTemplate)
        .createComponent(name = "filestore", plugin = "minio-component", dependencies = setOf("domain"))

    library(name = "shared", template = moduleWithFilestoreTemplate)

    module(name = "course", template = commonModuleTemplate)
    module(name = "exam", template = commonModuleTemplate)
    module(name = "certificate", template = moduleWithFilestoreTemplate)
        .createComponent(name = "certificate-authority-adapter", plugin = "spring-component", dependencies = setOf("domain"))
    module(name = "accounting", template = moduleWithFilestoreTemplate)
        .createComponent(name = "payment-provider-adapter", plugin = "spring-component", dependencies = setOf("domain"))
        .extendComponent(name = "web", dependencies = setOf("payment-provider-adapter"))

    bundle(name = "online-learning-platform", plugin = "spring-boot-bundle-module")

    packageStructureValidation {
        val basePackage = "ch.ergon.arciphant.example"
        basePackageName(basePackage)
        mapComponentNamesToPackageFragments("payment-provider-adapter" to "ppa")
        mapComponentNamesToPackageFragments("certificate-authority-adapter" to "caa")
        mapProjectPathsToAbsolutePackages(":online-learning-platform" to basePackage)
    }
}
