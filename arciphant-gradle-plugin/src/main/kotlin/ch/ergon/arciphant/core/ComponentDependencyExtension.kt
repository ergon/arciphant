package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.ComponentDependencyExtension.Companion.COMPONENT_EXTENSION_NAME
import ch.ergon.arciphant.core.model.*
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.plugins.ExtensionContainer
import java.util.*

/**
 * Registered as the `arciphantComponent` extension in every project, also in projects that are not managed by Arciphant.
 * Its invoke operator creates dependency notations for components of other modules, in the
 * same style as external dependencies:
 *
 * ```
 * dependencies {
 *     "domainApi"(arciphantComponent(module = "exam", component = "api"))
 * }
 * ```
 *
 * Arciphant resolves the target from the module configuration through the layout-specific
 * [ComponentDependencyFactory] and completes the dependency automatically (runtime and test fixtures
 * legs in the source set layout, the test fixtures dependency in the project layout) when it is added
 * to a supported configuration. In a project without components of its own (a bundle project or a project not
 * managed by Arciphant), only the runtime leg is added (source set layout); test fixtures are not linked.
 */
open class ComponentDependencyExtension internal constructor(
    private val modules: List<Module>,
    internal val registry: ComponentDependencyRegistry,
    private val componentDependencyFactory: ComponentDependencyFactory,
) {

    operator fun invoke(module: String, component: String): ProjectDependency {
        val targetModule = modules.getByName(module)
        val targetComponent = targetModule.getComponent(component)
        val dependency = componentDependencyFactory.create(targetModule, targetComponent)
        registry.register(dependency, targetComponent)
        return dependency
    }

    companion object {
        internal const val COMPONENT_EXTENSION_NAME = "arciphantComponent"
    }
}

internal fun ExtensionContainer.createComponentDependencyExtension(
    modules: List<Module>,
    componentDependencyFactory: ComponentDependencyFactory,
) {
    add(
        COMPONENT_EXTENSION_NAME,
        ComponentDependencyExtension(
            modules = modules,
            registry = ComponentDependencyRegistry(),
            componentDependencyFactory = componentDependencyFactory,
        )
    )
}


/**
 * Creates the layout-specific project dependency for a component of another module.
 */
internal fun interface ComponentDependencyFactory {
    fun create(module: FunctionalModule, component: Component): ProjectDependency
}

/**
 * Identifies the project dependencies created by Arciphant's component notations, by instance identity.
 * The completion mechanisms only act on dependencies known to this registry — a hand-written
 * `project(...)` dependency is left untouched. The registry also carries the resolved target
 * [Component] (including its test fixtures availability), so the completion needs no access to the
 * module model.
 */
internal class ComponentDependencyRegistry {

    private val components = IdentityHashMap<ProjectDependency, Component>()

    fun register(dependency: ProjectDependency, component: Component) {
        components[dependency] = component
    }

    fun findComponent(dependency: ProjectDependency): Component? = components[dependency]
}

internal fun Project.componentDependencyRegistry(): ComponentDependencyRegistry =
    extensions.getByType(ComponentDependencyExtension::class.java).registry
