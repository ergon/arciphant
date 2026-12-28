package ch.ergon.arciphant.dsl

import ch.ergon.arciphant.core.model.*
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.util.verify
import ch.ergon.arciphant.util.verifyName

class BundleModuleBuilder internal constructor(
    name: String,
    basePath: String?,
    projectDir: String?,
    internal val plugin: String?,
    internal val includes: Set<ModuleBuilder>
) : ModuleBuilder(name, basePath, projectDir)

internal enum class FunctionalModuleType {
    LIBRARY, DOMAIN
}

class FunctionalModuleBuilder internal constructor(
    name: String,
    basePath: String?,
    projectDir: String?,
    internal val templates: Set<ModuleTemplateBuilder>,
    internal val moduleType: FunctionalModuleType,
    internal val optIn: Boolean = false,
) : ModuleBuilder(name, basePath, projectDir) {
    internal val componentsBuilder = ComponentsBuilder()
    internal val namedLibraries = mutableSetOf<FunctionalModuleBuilder>()

    /**
     * The module uses the given [libraries]: its components depend on the same-named components of these libraries.
     * Several calls add up. Only libraries can be used, and each needs a component name in common with the module.
     */
    fun usesLibraries(vararg libraries: FunctionalModuleBuilder): FunctionalModuleBuilder {
        namedLibraries.addAll(libraries)
        return this
    }

    /**
     * [dependencies] become implementation dependencies of the component; [apiDependencies] become api
     * dependencies, which are additionally exposed to the component's consumers. The sets are separate —
     * a component listed in [apiDependencies] or [friendDependencies] does not need to be repeated in [dependencies].
     *
     * [friendDependencies] become implementation dependencies, and the component may additionally access the Kotlin
     * `internal` declarations of these components. Only supported in the source set component layout.
     *
     * A component that is not [exposed] is hidden: only components of its own module may depend on it. An exposed
     * component must not have an api dependency on a hidden component of its module, since that would pass the hidden
     * component on to other modules. For the same reason, the same-named component of a library that the module uses
     * must not be hidden.
     */
    fun createComponent(
        name: String,
        plugin: String? = null,
        dependencies: Set<String> = emptySet(),
        apiDependencies: Set<String> = emptySet(),
        friendDependencies: Set<String> = emptySet(),
        withTestSourceSet: Boolean? = null,
        withTestFixturesSourceSet: Boolean? = null,
        exposed: Boolean = true,
    ): FunctionalModuleBuilder {
        componentsBuilder.doCreateComponent(
            name = name,
            plugin = plugin,
            apiDependencies = apiDependencies,
            implementationDependencies = dependencies,
            friendDependencies = friendDependencies,
            withTestSourceSet = withTestSourceSet,
            withTestFixturesSourceSet = withTestFixturesSourceSet,
            exposed = exposed,
        )
        return this
    }

    /**
     * Adds the given dependencies to an already declared (typically inherited) component. If [plugin] or [exposed] is
     * set, it replaces the value of the component; otherwise the existing value remains untouched.
     *
     * A component that is not [exposed] is hidden: only components of its own module may depend on it. An exposed
     * component must not have an api dependency on a hidden component of its module, since that would pass the hidden
     * component on to other modules. For the same reason, the same-named component of a library that the module uses
     * must not be hidden.
     */
    fun extendComponent(
        name: String,
        plugin: String? = null,
        dependencies: Set<String> = emptySet(),
        apiDependencies: Set<String> = emptySet(),
        friendDependencies: Set<String> = emptySet(),
        exposed: Boolean? = null,
    ): FunctionalModuleBuilder {
        componentsBuilder.doExtendComponent(
            name = name,
            plugin = plugin,
            apiDependencies = apiDependencies,
            implementationDependencies = dependencies,
            friendDependencies = friendDependencies,
            exposed = exposed,
        )
        return this
    }

}

class ModuleTemplateBuilder internal constructor(
    internal val extends: List<ModuleTemplateBuilder>,
) {
    internal val componentsBuilder = ComponentsBuilder()
    internal val namedLibraries = mutableSetOf<FunctionalModuleBuilder>()

    /**
     * Every module built from this template, or from a template that extends it, uses the given [libraries]. Several
     * calls add up. A library built from this template cannot be named here, since it would use itself.
     */
    fun usesLibraries(vararg libraries: FunctionalModuleBuilder): ModuleTemplateBuilder {
        namedLibraries.addAll(libraries)
        return this
    }

    /**
     * [dependencies] become implementation dependencies of the component; [apiDependencies] become api
     * dependencies, which are additionally exposed to the component's consumers. The sets are separate —
     * a component listed in [apiDependencies] or [friendDependencies] does not need to be repeated in [dependencies].
     *
     * [friendDependencies] become implementation dependencies, and the component may additionally access the Kotlin
     * `internal` declarations of these components. Only supported in the source set component layout.
     *
     * A component that is not [exposed] is hidden: only components of its own module may depend on it. An exposed
     * component must not have an api dependency on a hidden component of its module, since that would pass the hidden
     * component on to other modules. For the same reason, the same-named component of a library that the module uses
     * must not be hidden.
     */
    fun createComponent(
        name: String,
        plugin: String? = null,
        dependencies: Set<String> = emptySet(),
        apiDependencies: Set<String> = emptySet(),
        friendDependencies: Set<String> = emptySet(),
        withTestSourceSet: Boolean? = null,
        withTestFixturesSourceSet: Boolean? = null,
        exposed: Boolean = true,
    ): ModuleTemplateBuilder {
        componentsBuilder.doCreateComponent(
            name = name,
            plugin = plugin,
            apiDependencies = apiDependencies,
            implementationDependencies = dependencies,
            friendDependencies = friendDependencies,
            withTestSourceSet = withTestSourceSet,
            withTestFixturesSourceSet = withTestFixturesSourceSet,
            exposed = exposed,
        )
        return this
    }

    /**
     * Adds the given dependencies to an already declared (typically inherited) component. If [plugin] or [exposed] is
     * set, it replaces the value of the component; otherwise the existing value remains untouched.
     *
     * A component that is not [exposed] is hidden: only components of its own module may depend on it. An exposed
     * component must not have an api dependency on a hidden component of its module, since that would pass the hidden
     * component on to other modules. For the same reason, the same-named component of a library that the module uses
     * must not be hidden.
     */
    fun extendComponent(
        name: String,
        plugin: String? = null,
        dependencies: Set<String> = emptySet(),
        apiDependencies: Set<String> = emptySet(),
        friendDependencies: Set<String> = emptySet(),
        exposed: Boolean? = null,
    ): ModuleTemplateBuilder {
        componentsBuilder.doExtendComponent(
            name = name,
            plugin = plugin,
            apiDependencies = apiDependencies,
            implementationDependencies = dependencies,
            friendDependencies = friendDependencies,
            exposed = exposed,
        )
        return this
    }
}

internal class ComponentsBuilder {
    internal val components = mutableListOf<Component>()
    internal val componentExtensions = mutableMapOf<String, ComponentExtension>()

    fun doCreateComponent(
        name: String,
        plugin: String?,
        apiDependencies: Set<String>,
        implementationDependencies: Set<String>,
        friendDependencies: Set<String>,
        withTestSourceSet: Boolean?,
        withTestFixturesSourceSet: Boolean?,
        exposed: Boolean,
    ) {
        verifyName(name, "component")
        val dependencies = mapDependencies(apiDependencies, implementationDependencies, friendDependencies)
        components.add(
            Component(
                reference = ComponentReference(name),
                plugin = plugin?.let { Plugin(it) },
                dependsOn = dependencies,
                withTestSourceSet = withTestSourceSet,
                withTestFixturesSourceSet = withTestFixturesSourceSet,
                exposed = exposed,
            )
        )
    }

    fun doExtendComponent(
        name: String,
        plugin: String?,
        apiDependencies: Set<String>,
        implementationDependencies: Set<String>,
        friendDependencies: Set<String>,
        exposed: Boolean?,
    ) {
        val extension = ComponentExtension(
            plugin = plugin?.let { Plugin(it) },
            additionalDependencies = mapDependencies(apiDependencies, implementationDependencies, friendDependencies),
            exposed = exposed,
        )
        verify(componentExtensions.putIfAbsent(name, extension) == null) {
            "Component '$name' has already been extended in the current context."
        }
    }

    private fun mapDependencies(
        apiDependencies: Set<String>,
        implementationDependencies: Set<String>,
        friendDependencies: Set<String>,
    ) = apiDependencies.toDependencies(API) +
            implementationDependencies.toDependencies(IMPLEMENTATION) +
            friendDependencies.toDependencies(IMPLEMENTATION, friend = true)

    private fun Set<String>.toDependencies(type: DependencyType, friend: Boolean = false) =
        map { Dependency(ComponentReference(it), type, friend) }.toSet()
}

internal class ComponentExtension(
    val plugin: Plugin?,
    val additionalDependencies: Set<Dependency>,
    val exposed: Boolean?,
)

sealed class ModuleBuilder(internal val name: String, internal val basePath: String?, internal val projectDir: String?) {
    init {
        verify(projectDir == null || projectDir.isNotBlank()) { "Project directory of module '$name' must not be blank." }
    }
}
