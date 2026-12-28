package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.ComponentLayout.SOURCE_SET
import ch.ergon.arciphant.core.model.*
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.dsl.*
import ch.ergon.arciphant.dsl.FunctionalModuleType.DOMAIN
import ch.ergon.arciphant.dsl.FunctionalModuleType.LIBRARY
import ch.ergon.arciphant.util.verify

internal class ModuleRepository(private val dsl: ArciphantDsl) {

    fun load(): List<Module> {
        val modules = dsl.functionalModules.map { it.create() } + dsl.bundleModules.map { it.createBundleModule() }
        modules.verifyDistinctProjectPaths()
        return modules
    }

    private fun List<Module>.verifyDistinctProjectPaths() {
        val paths = mutableSetOf<List<String>>()
        forEach { module ->
            verify(paths.add(module.reference.path)) {
                "Module with name '${module.reference.name}' has already been declared."
            }
        }
    }

    private fun FunctionalModuleBuilder.create(): FunctionalModule {
        val components = build()
        components.validate()
        verifyNoHiddenApiDependencies(components)
        return when (moduleType) {
            LIBRARY -> LibraryModule(this.reference(), components, projectDir)
            DOMAIN -> DomainModule(this.reference(), components, projectDir)
        }
    }

    private fun FunctionalModuleBuilder.verifyNoHiddenApiDependencies(components: Set<Component>) {
        val hiddenReferences = components.filterNot { it.exposed }.map { it.reference }.toSet()
        components.filter { it.exposed }.forEach { component ->
            component.dependsOn.filter { it.type == API }.forEach { dependency ->
                verify(dependency.component !in hiddenReferences) {
                    "Component '${component.reference.name}' of module '$name' is exposed but has an api dependency on component '${dependency.component.name}', which is not exposed."
                }
            }
        }
    }

    private fun FunctionalModuleBuilder.build(): Set<Component> {
        return componentsBuilder.build(inheritedComponents = templates.flatMap { it.build() })
    }

    private fun ModuleTemplateBuilder.build(): Set<Component> {
        return componentsBuilder.build(inheritedComponents = extends.flatMap { it.build() })

    }

    private fun ComponentsBuilder.build(inheritedComponents: List<Component>): Set<Component> {
        val componentsByName = (inheritedComponents + components).toDistinctMap()
        componentExtensions.forEach { (componentName, extension) ->
            val existingComponent = componentsByName.getOrThrow(componentName)
            componentsByName[componentName] = existingComponent.extend(extension)
        }
        return componentsByName.values.toSet()
    }

    private fun List<Component>.toDistinctMap(): MutableMap<String, Component> {
        val componentsByName = mutableMapOf<String, Component>()
        forEach {
            verify(componentsByName.putIfAbsent(it.reference.name, it) == null) {
                "Component with name '${it.reference.name}' has already been declared. Use 'extendComponent' instead of 'createComponent' to extend an existing component."
            }
        }
        return componentsByName
    }

    private fun Map<String, Component>.getOrThrow(componentName: String): Component {
        val existingComponent = get(componentName)
        verify(existingComponent != null) {
            "Component with name '$componentName' does not exist. Use 'createComponent' instead of 'extendComponent' to create a new component."
        }
        return existingComponent
    }

    private fun Component.extend(extension: ComponentExtension) = Component(
        reference = reference,
        plugin = extension.plugin ?: plugin,
        dependsOn = dependsOn + extension.additionalDependencies,
        withTestSourceSet = withTestSourceSet,
        withTestFixturesSourceSet = withTestFixturesSourceSet,
        exposed = extension.exposed ?: exposed,
    )

    private fun Collection<Component>.validate() = forEach { it.validate() }

    private fun Component.validate() {
        when (dsl.componentLayout) {
            PROJECT -> {
                PROJECT.verifyConfigNotPresent(this::withTestSourceSet)
                PROJECT.verifyConfigNotPresent(this::withTestFixturesSourceSet)
                PROJECT.verifyConfigNotPresent(this.friendDependencies, "friendDependencies")
            }
            SOURCE_SET -> {
                // no forbidden config
            }
        }
    }

    private val Component.friendDependencies get() = dependsOn.filter { it.friend }.ifEmpty { null }

    private fun BundleModuleBuilder.createBundleModule(): BundleModule {
        return BundleModule(
            reference = reference(),
            plugin = plugin?.let { Plugin(it) },
            includes = includes.ifEmpty { dsl.functionalModules }.map { it.reference() }.toSet(),
            projectDir = projectDir,
        )
    }

    private fun ModuleBuilder.reference() = ModuleReference(
        parentProjectPath = (basePath ?: dsl.defaultBasePath)?.split(":", "/").orEmpty(),
        name = name
    )

}
