package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.model.BundleModule
import ch.ergon.arciphant.core.model.FunctionalModule
import ch.ergon.arciphant.core.model.Module
import ch.ergon.arciphant.core.model.Plugin
import org.gradle.api.Project

/**
 * Base of the layout-specific configurers, which apply the configuration derived from the Arciphant
 * settings to the Gradle projects.
 *
 * For every project, the configurer first registers the `arciphant` project extension (see [registerExtension]),
 * parameterized with the layout-specific [componentDependencyFactory]. Registering it here (instead of in a separate
 * callback) guarantees that the extension exists before anything that relies on it runs: the layout-specific
 * configuration itself (which uses the extension's [ComponentDependencyRegistry] and nests further extensions in it)
 * and the build scripts (including their Kotlin DSL accessor generation).
 *
 * In projects without components of their own — bundle projects and projects that are not managed by Arciphant (e.g.
 * an end-to-end test project) — component dependencies are completed by [configureProjectWithoutComponents]: as far
 * as needed to resolve correctly, but without linking test fixtures.
 */
internal abstract class LayoutConfigurer(projectConfigs: List<GradleProjectConfig>) {

    private val modules: List<Module> = projectConfigs.map { it.module }.distinct()

    private val modulesByReference = modules.associateBy { it.reference }

    private val projectConfigsByPath = projectConfigs.associateBy { it.path.value }

    fun configure(project: Project) {
        val config = projectConfigsByPath[project.path]
        val withoutComponents = config == null || config is GradleBundleModuleProjectConfig

        registerExtension(project)

        if (withoutComponents) configureProjectWithoutComponents(project)
        if (config != null) doConfigure(project, config)
    }

    /**
     * Registers the `arciphant` project extension, unless it already exists. [configure] does this as well; it is
     * exposed separately for code that nests extensions in it before the project is configured (in the project
     * layout, [configure] only runs in `beforeEvaluate`).
     */
    fun registerExtension(project: Project) {
        project.createArciphantProjectExtension(
            modules = modules,
            componentDependencyFactory = componentDependencyFactory(project),
        )
    }

    protected abstract fun componentDependencyFactory(project: Project): ComponentDependencyFactory

    /**
     * Configures the completion of component dependencies in a project without components of its own (a bundle
     * project or a project not managed by Arciphant). Its `arciphant` extension is already registered.
     */
    protected open fun configureProjectWithoutComponents(project: Project) {}

    protected abstract fun doConfigure(project: Project, config: GradleProjectConfig)

    /**
     * The functional modules of this bundle, including those of included bundles (transitively). A bundle only
     * depends on the production code of an included bundle, which already bundles its modules — but since a bundle
     * has no test fixtures of its own, the tests of the bundle get the test fixtures of these modules directly.
     */
    protected fun BundleModule.includedFunctionalModules(): Set<FunctionalModule> =
        includedFunctionalModules(visitedBundles = mutableSetOf())

    private fun BundleModule.includedFunctionalModules(visitedBundles: MutableSet<BundleModule>): Set<FunctionalModule> {
        if (!visitedBundles.add(this)) return emptySet()
        return includes.flatMap {
            when (val module = modulesByReference[it]) {
                is FunctionalModule -> setOf(module)
                is BundleModule -> module.includedFunctionalModules(visitedBundles)
                null -> emptySet()
            }
        }.toSet()
    }
}

internal fun Plugin.applyTo(project: Project) = project.pluginManager.apply(id)
