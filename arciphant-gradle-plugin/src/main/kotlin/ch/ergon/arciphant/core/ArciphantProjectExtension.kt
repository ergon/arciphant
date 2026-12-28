package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.ArciphantProjectExtension.Companion.ARCIPHANT_PROJECT_EXTENSION_NAME
import ch.ergon.arciphant.core.model.*
import ch.ergon.arciphant.util.arciphantPreconditionError
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.plugins.ExtensionContainer
import java.util.*

/**
 * Registered as the `arciphant` extension in every project, also in projects that are not managed by Arciphant.
 * Its [component] function creates dependency notations for components of other modules, in the same style as
 * external dependencies:
 *
 * ```
 * dependencies {
 *     "domainApi"(arciphant.component(module = "exam", component = "api"))
 *     "domainApi"(arciphant.component("exam:api")) // short form
 * }
 * ```
 *
 * Arciphant resolves the target from the module configuration through the layout-specific
 * [ComponentDependencyFactory] and completes the dependency automatically (runtime and test fixtures
 * legs in the source set layout, the test fixtures dependency in the project layout) when it is added
 * to a supported configuration. In a project without components of its own (a bundle project or a project not
 * managed by Arciphant), only the runtime leg is added (source set layout); test fixtures are not linked.
 *
 * Features that only make sense in some projects are registered as nested extensions, so that the Kotlin DSL
 * accessors exist exactly where they can be used: `customizeComponent` and `customizeAllComponents` in the
 * functional module projects of the source set layout, `reports` in the root project. Being nested (instead of
 * using a project-specific type of this extension), the `arciphant` accessor of a precompiled script plugin works
 * in every project the plugin is applied to.
 */
open class ArciphantProjectExtension internal constructor(
    private val modules: List<Module>,
    internal val registry: ComponentDependencyRegistry,
    private val componentDependencyFactory: ComponentDependencyFactory,
) {

    fun component(module: String, component: String): ProjectDependency {
        val targetModule = modules.getByName(module)
        val targetComponent = targetModule.getComponent(component)
        val dependency = componentDependencyFactory.create(targetModule, targetComponent)
        registry.register(dependency, targetModule, targetComponent)
        return dependency
    }

    /**
     * Short form of [component] with module and component in one path: `"course:api"`. A leading colon is optional
     * (`":course:api"`), in the style of Gradle project paths.
     */
    fun component(path: String): ProjectDependency {
        val segments = path.removePrefix(":").split(":")
        if (segments.size != 2 || segments.any { it.isBlank() }) {
            arciphantPreconditionError(
                "invalid component path '$path'. Expected '<module>:<component>', e.g. 'course:api'."
            )
        }
        val (module, component) = segments
        return component(module = module, component = component)
    }

    companion object {
        internal const val ARCIPHANT_PROJECT_EXTENSION_NAME = "arciphant"
    }
}

/**
 * Registers the `arciphant` extension, unless it already exists. Created through Gradle (instead of added as an
 * instance), so that the extension is [ExtensionAware] and can carry the nested extensions.
 */
internal fun Project.createArciphantProjectExtension(
    modules: List<Module>,
    componentDependencyFactory: ComponentDependencyFactory,
) {
    if (hasArciphantProjectExtension()) return
    extensions.create(
        ARCIPHANT_PROJECT_EXTENSION_NAME,
        ArciphantProjectExtension::class.java,
        modules,
        ComponentDependencyRegistry(),
        componentDependencyFactory,
    )
}

internal fun Project.hasArciphantProjectExtension(): Boolean =
    extensions.findByName(ARCIPHANT_PROJECT_EXTENSION_NAME) != null

internal fun Project.arciphantProjectExtension(): ArciphantProjectExtension =
    extensions.getByType(ArciphantProjectExtension::class.java)

/** The container of the extensions nested in the `arciphant` extension. */
internal fun Project.arciphantNestedExtensions(): ExtensionContainer =
    (arciphantProjectExtension() as ExtensionAware).extensions

/**
 * Creates the layout-specific project dependency for a component of another module.
 */
internal fun interface ComponentDependencyFactory {
    fun create(module: FunctionalModule, component: Component): ProjectDependency
}

/**
 * Identifies the project dependencies created by Arciphant's component notations, by instance identity.
 * The completion mechanisms only act on dependencies known to this registry — a hand-written
 * `project(...)` dependency is left untouched. The registry also carries the resolved [ComponentTarget]
 * (including the test fixtures availability of its component), so the completion needs no lookup in the
 * module model.
 */
internal class ComponentDependencyRegistry {

    private val targets = IdentityHashMap<ProjectDependency, ComponentTarget>()

    fun register(dependency: ProjectDependency, module: FunctionalModule, component: Component) {
        targets[dependency] = ComponentTarget(module, component)
    }

    fun findTarget(dependency: ProjectDependency): ComponentTarget? = targets[dependency]
}

internal data class ComponentTarget(val module: FunctionalModule, val component: Component)

internal fun Project.componentDependencyRegistry(): ComponentDependencyRegistry =
    arciphantProjectExtension().registry
