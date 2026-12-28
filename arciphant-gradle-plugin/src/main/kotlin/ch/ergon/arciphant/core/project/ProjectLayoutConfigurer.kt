package ch.ergon.arciphant.core.project

import ch.ergon.arciphant.core.*
import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.model.DependencyType
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.LibraryModule
import ch.ergon.arciphant.util.arciphantError
import org.gradle.api.Project
import org.gradle.jvm.tasks.Jar

internal class ProjectLayoutConfigurer(
    settings: GlobalSettings,
    private val projectConfigs: List<GradleProjectConfig>
) : LayoutConfigurer(projectConfigs) {

    private val projectComponentSettings = settings.projectComponentSettings

    private val componentConfigs = projectConfigs.filterIsInstance<GradleComponentProjectConfig>()

    private val libraryComponents = componentConfigs.filter { it.module is LibraryModule }

    override fun componentDependencyFactory(project: Project) = project.projectLayoutComponentDependency()

    override fun doConfigure(project: Project, config: GradleProjectConfig) {
        when (config) {
            is GradleBundleModuleProjectConfig -> config.applyBundleModuleConfig(project)
            is GradleComponentProjectConfig -> config.applyComponentConfig(project)
            is GradleFunctionalModuleProjectConfig -> arciphantError(
                "unexpected functional module project '${config.path.value}' in component layout '$PROJECT'."
            )
        }
    }

    private fun GradleBundleModuleProjectConfig.applyBundleModuleConfig(bundleModuleProject: Project) {
        module.plugin?.applyTo(bundleModuleProject)

        projectConfigs.filter { module.includes.contains(it.module.reference) }.forEach {
            bundleModuleProject.addMainDependency(type = IMPLEMENTATION, path = it.path)
        }

        // the tests of a bundle get the test fixtures of all components of the bundled modules (also through
        // included bundles), like the tests of a component get the test fixtures of its dependencies
        val includedModules = module.includedFunctionalModules()
        componentConfigs.filter { it.module in includedModules }.forEach {
            bundleModuleProject.addBundleTestFixturesDependency(it.path)
        }
    }

    private fun GradleComponentProjectConfig.applyComponentConfig(componentProject: Project) {
        // completes component dependencies declared with the 'arciphant.component' notation in dependencies blocks
        ProjectLayoutComponentDependencyCompleter(
            project = componentProject,
            registry = componentProject.componentDependencyRegistry(),
            sourceModule = module,
            sourceComponent = component,
        ).register()

        componentProject.createBundleTestFixturesElements()

        component.plugin?.applyTo(componentProject)

        component.dependsOn.forEach {
            val dependencyProjectPath = module.gradleProjectPath(it.component)
            componentProject.addDependency(it.type, dependencyProjectPath)
        }

        if (module is DomainModule) {
            libraryComponents.filter { it.component.reference == component.reference }.forEach { library ->
                val dependencyProjectPath = library.module.gradleProjectPath(library.component)
                componentProject.addDependency(API, dependencyProjectPath)
            }
        }

        configureArchiveBaseName(componentProject)
    }

    private fun Project.addDependency(type: DependencyType, path: GradleProjectPath) {
        addMainDependency(type, path)
        addTestFixturesDependency(type, path)
    }

    private fun GradleComponentProjectConfig.configureArchiveBaseName(componentProject: Project) {
        if (!projectComponentSettings.disableQualifiedArchiveBaseName) {
            componentProject.tasks.withType(Jar::class.java).configureEach {
                this.archiveBaseName.set(module.createQualifiedComponentName(component))
            }
        }
    }

}
