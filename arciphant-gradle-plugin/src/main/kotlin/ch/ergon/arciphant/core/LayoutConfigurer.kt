package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.model.BundleModule
import ch.ergon.arciphant.core.model.FunctionalModule
import ch.ergon.arciphant.core.model.Module
import ch.ergon.arciphant.core.model.Plugin
import org.gradle.api.Project

/**
 * Base of the layout-specific configurers, which apply the configuration derived from the Arciphant
 * settings to the Gradle projects. Projects that are not managed by Arciphant are ignored.
 *
 * For every managed project, the configurer first registers the `component` dependency notation extension,
 * parameterized with the layout-specific [componentDependencyFactory]. Registering it here (instead of in
 * a separate callback) guarantees that the extension exists before anything that relies on it runs: the
 * layout-specific configuration itself (which uses the extension's [ComponentDependencyRegistry]) and the
 * build scripts (including their Kotlin DSL accessor generation). Deliberately, projects where the notation
 * is not supported do not get the extension — using it there would not be completed, so it fails at compile
 * time instead: this applies to unmanaged projects and to bundle projects, which bundle whole modules and
 * must not depend on individual components.
 */
internal abstract class LayoutConfigurer(projectConfigs: List<GradleProjectConfig>) {

    private val modules: List<Module> = projectConfigs.map { it.module }.distinct()

    private val modulesByReference = modules.associateBy { it.reference }

    private val projectConfigsByPath = projectConfigs.associateBy { it.path.value }

    fun configure(project: Project) {
        val config = projectConfigsByPath[project.path] ?: return

        if (config !is GradleBundleModuleProjectConfig) {
            project.extensions.createComponentDependencyExtension(
                modules = modules,
                componentDependencyFactory = componentDependencyFactory(project),
            )
        }
        doConfigure(project, config)
    }

    protected abstract fun componentDependencyFactory(project: Project): ComponentDependencyFactory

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
