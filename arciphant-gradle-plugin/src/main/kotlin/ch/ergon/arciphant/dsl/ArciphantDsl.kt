package ch.ergon.arciphant.dsl

import ch.ergon.arciphant.core.ComponentLayout
import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.ComponentLayout.SOURCE_SET
import ch.ergon.arciphant.util.verifyName

open class ArciphantDsl {

    internal var defaultBasePath: String? = null
    internal var disableProjectFolderCreation: Boolean = false
    internal var disableQualifiedArchiveBaseName: Boolean? = null
    internal var componentLayout: ComponentLayout = PROJECT
    internal var withTestSourceSet: Boolean? = null
    internal var withTestFixturesSourceSet: Boolean? = null
    internal var testSourceSetName: ((String) -> String)? = null
    internal var testFixturesSourceSetName: ((String) -> String)? = null

    internal val functionalModules = mutableListOf<FunctionalModuleBuilder>()
    internal val bundleModules = mutableSetOf<BundleModuleBuilder>()

    internal val packageStructureValidation = PackageStructureValidationBuilder()

    fun basePath(basePath: String) {
        defaultBasePath = basePath
    }

    fun disableProjectFolderCreation() {
        disableProjectFolderCreation = true
    }

    fun disableQualifiedArchiveBaseName() {
        disableQualifiedArchiveBaseName = true
    }

    fun projectSetComponentLayout() = componentLayout(PROJECT)

    fun sourceSetComponentLayout() = componentLayout(SOURCE_SET)

    private fun componentLayout(componentLayout: ComponentLayout) {
        this.componentLayout = componentLayout
    }

    fun withTestSourceSet(withTestSourceSet: Boolean) {
        this.withTestSourceSet = withTestSourceSet
    }

    fun withTestFixturesSourceSet(withTestFixturesSourceSet: Boolean) {
        this.withTestFixturesSourceSet = withTestFixturesSourceSet
    }

    fun testSourceSetName(testSourceSetName: (String) -> String) {
        this.testSourceSetName = testSourceSetName
    }

    fun testFixturesSourceSetName(testFixturesSourceSetName: (String) -> String) {
        this.testFixturesSourceSetName = testFixturesSourceSetName
    }

    fun template(extends: ModuleTemplateBuilder) = template(extends = listOf(extends))

    fun template(extends: List<ModuleTemplateBuilder> = emptyList()): ModuleTemplateBuilder {
        return ModuleTemplateBuilder(extends)
    }

    /**
     * A library with [optIn] = true is used only by the modules that name it in `usesLibraries(...)`. Without it,
     * every domain module uses the library; other libraries still have to name it.
     */
    fun library(
        name: String,
        basePath: String? = null,
        projectDir: String? = null,
        template: ModuleTemplateBuilder,
        optIn: Boolean = false,
    ) = library(name, basePath, projectDir, setOf(template), optIn)

    /**
     * A library with [optIn] = true is used only by the modules that name it in `usesLibraries(...)`. Without it,
     * every domain module uses the library; other libraries still have to name it.
     */
    fun library(
        name: String,
        basePath: String? = null,
        projectDir: String? = null,
        templates: Set<ModuleTemplateBuilder> = emptySet(),
        optIn: Boolean = false,
    ): FunctionalModuleBuilder {
        verifyName(name, "library")
        return FunctionalModuleBuilder(
            name,
            basePath,
            projectDir,
            templates,
            FunctionalModuleType.LIBRARY,
            optIn
        ).also { functionalModules.add(it) }
    }

    fun module(name: String, basePath: String? = null, projectDir: String? = null, template: ModuleTemplateBuilder) =
        module(name, basePath, projectDir, setOf(template))

    fun module(
        name: String,
        basePath: String? = null,
        projectDir: String? = null,
        templates: Set<ModuleTemplateBuilder> = emptySet()
    ): FunctionalModuleBuilder {
        verifyName(name, "module")
        return FunctionalModuleBuilder(
            name,
            basePath,
            projectDir,
            templates,
            FunctionalModuleType.DOMAIN
        ).also { functionalModules.add(it) }
    }

    fun bundle(
        name: String,
        basePath: String? = null,
        plugin: String? = null,
        includes: Set<ModuleBuilder> = emptySet(),
        projectDir: String? = null,
    ): BundleModuleBuilder {
        return BundleModuleBuilder(
            name = name,
            basePath = basePath,
            projectDir = projectDir,
            plugin = plugin,
            includes = includes
        ).also { bundleModules.add(it) }
    }

    fun packageStructureValidation(block: PackageStructureValidationDsl.() -> Unit) {
        packageStructureValidation.block()
    }

}
