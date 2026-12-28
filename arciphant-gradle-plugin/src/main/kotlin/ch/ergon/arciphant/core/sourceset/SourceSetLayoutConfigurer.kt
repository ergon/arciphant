package ch.ergon.arciphant.core.sourceset

import ch.ergon.arciphant.core.*
import ch.ergon.arciphant.core.ComponentLayout.SOURCE_SET
import ch.ergon.arciphant.core.GradlePluginIds.JAVA
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.LibraryModule
import ch.ergon.arciphant.util.arciphantError
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.TEST_RUNTIME_ONLY_CONFIGURATION_NAME

internal class SourceSetLayoutConfigurer(
    settings: GlobalSettings,
    private val projectConfigs: List<GradleProjectConfig>
) : LayoutConfigurer(projectConfigs) {

    private val sourceSetComponentSettings = settings.sourceSetComponentSettings

    private val libraryModules = projectConfigs.filterIsInstance<GradleFunctionalModuleProjectConfig>()
        .filter { it.module is LibraryModule }

    override fun componentDependencyFactory(project: Project) = project.sourceSetLayoutComponentDependency()

    /**
     * A component dependency declared in a project without components of its own (a bundle project or a project not
     * managed by Arciphant) is completed with the runtime leg only, so that its runtime classpath gets the runtime
     * dependencies of the target component. Test fixtures are not linked. Deferred like [doConfigure], since the
     * source sets only exist once the java plugin is applied.
     */
    override fun configureProjectWithoutComponents(project: Project) {
        project.pluginManager.withPlugin(JAVA) {
            SourceSetLayoutComponentDependencyCompleter(
                project = project,
                registry = project.componentDependencyRegistry(),
                sourceModule = null,
                dependencyFactory = SourceSetDependencyFactory(project, sourceSetComponentSettings),
            ).registerProjectWithoutComponents()
        }
    }

    override fun doConfigure(project: Project, config: GradleProjectConfig) {
        // This runs in lifecycle.beforeProject, i.e. before any other configuration of the project —
        // including the JVM plugin application that creates the source set container and the 'test'
        // and 'classes' tasks (typically done in the root project's allprojects block). Defer until
        // the java plugin (applied directly or through kotlin.jvm / java-library) is available.
        project.pluginManager.withPlugin(JAVA) {
            // created in every Arciphant module project (also bundle modules, not only functional modules containing components),
            // so convention plugins applied to all subprojects projects can declare dependencies on them unconditionally
            project.createSharedConfigurations()

            when (config) {
                is GradleBundleModuleProjectConfig -> config.applyBundleModuleConfig(project)
                is GradleFunctionalModuleProjectConfig -> config.applyFunctionalModuleConfig(project)
                is GradleComponentProjectConfig -> unexpectedComponentLayoutError(config.path)
            }
        }

        project.afterEvaluate {
            if (!project.pluginManager.hasPlugin(JAVA)) project.noJvmPluginError()
        }
    }

    private fun GradleBundleModuleProjectConfig.applyBundleModuleConfig(bundleModuleProject: Project) {
        bundleModuleProject.configureBundleRuntimeClasspaths()

        projectConfigs.filter { module.includes.contains(it.module.reference) }.forEach {
            when (it) {
                is GradleFunctionalModuleProjectConfig -> {
                    it.module.components.forEach { component ->
                        bundleModuleProject.addSourceSetComponentDependency(it.path, component.reference.name)
                    }
                }

                is GradleBundleModuleProjectConfig -> {
                    bundleModuleProject.addMainDependency(
                        type = IMPLEMENTATION,
                        path = it.path,
                    )
                }

                is GradleComponentProjectConfig -> {
                    unexpectedComponentLayoutError(it.path)
                }
            }
        }

        addBundleTestFixturesDependencies(bundleModuleProject)
        applyBundlePlugin(bundleModuleProject)
    }

    /**
     * The tests of a bundle get the test fixtures of all components of the bundled modules (also through included
     * bundles), like the tests of a component get the test fixtures of its dependencies. Test fixtures are never
     * packaged, so they only end up on the test classpaths of the bundle.
     */
    private fun GradleBundleModuleProjectConfig.addBundleTestFixturesDependencies(bundleModuleProject: Project) {
        val includedModules = module.includedFunctionalModules()
        projectConfigs.filterIsInstance<GradleFunctionalModuleProjectConfig>()
            .filter { it.module in includedModules }
            .forEach { config ->
                config.module.components
                    .filter { it.withTestFixturesSourceSet ?: sourceSetComponentSettings.withTestFixturesSourceSet }
                    .forEach { component ->
                        val testFixturesName = sourceSetComponentSettings.testFixturesSourceSetName(component.reference.name)
                        bundleModuleProject.dependencies.add(
                            TEST_IMPLEMENTATION_CONFIGURATION_NAME,
                            bundleModuleProject.projectDependency(config.path.value, testFixturesName.apiElementsConfigurationName()),
                        )
                        bundleModuleProject.dependencies.add(
                            TEST_RUNTIME_ONLY_CONFIGURATION_NAME,
                            bundleModuleProject.projectDependency(config.path.value, testFixturesName.runtimeElementsConfigurationName()),
                        )
                    }
            }
    }

    private fun GradleBundleModuleProjectConfig.applyBundlePlugin(bundleModuleProject: Project) {
        module.plugin?.applyTo(bundleModuleProject)
    }

    private fun GradleFunctionalModuleProjectConfig.applyFunctionalModuleConfig(moduleProject: Project) {
        val kotlinAssociations = KotlinAssociations(moduleProject)
        val sourceSetsByComponent = module.components.associateWith { component ->
            SourceSetFactory(moduleProject, kotlinAssociations).createComponent(
                name = component.reference.name,
                settings = sourceSetComponentSettings,
                withTestSourceSet = component.withTestSourceSet,
                withTestFixturesSourceSet = component.withTestFixturesSourceSet,
            )
        }

        moduleProject.createCustomizeComponentExtensions(
            sourceSetsByComponent.mapKeys { (component, _) -> component.reference.name }
        )

        val dependencyFactory = SourceSetDependencyFactory(moduleProject, sourceSetComponentSettings)

        // completes component dependencies declared with the 'arciphant.component' notation in dependencies blocks
        val dependencyCompleter = SourceSetLayoutComponentDependencyCompleter(
            project = moduleProject,
            registry = moduleProject.componentDependencyRegistry(),
            sourceModule = module,
            dependencyFactory = dependencyFactory,
        )
        sourceSetsByComponent.values.forEach { dependencyCompleter.register(it) }
        sourceSetsByComponent.forEach { (component, sourceSets) ->
            component.dependsOn.forEach { dependency ->
                val target = sourceSetsByComponent.entries.singleOrNull {
                    it.key.reference == dependency.component
                } ?: throw IllegalArgumentException(
                    "Arciphant configuration error: Component '${component.reference.name}' depends on unknown component '${dependency.component.name}' in module '${module.reference.name}'."
                )
                dependencyFactory.addSourceSetDependency(
                    type = dependency.type,
                    sourceSet = sourceSets.production,
                    dependency = target.value.production
                )
                if (dependency.friend) {
                    associateFriend(kotlinAssociations, sourceSets, target.value)
                }
            }

            if (module is DomainModule) {
                libraryModules.forEach { library ->
                    library.module.components
                        .filter { it.reference == component.reference }
                        .forEach { libraryComponent ->
                            dependencyFactory.addComponentDependency(
                                type = API,
                                sourceSets = sourceSets,
                                projectPath = library.path.value,
                                component = libraryComponent,
                            )
                        }
                }
            }
        }

        applyComponentPlugins(moduleProject)
    }

    /**
     * Gradle plugins can only be applied to projects, so the plugins of all components are applied to the module
     * project — each plugin once, even if several components register it. They are applied last, so that they can
     * rely on everything Arciphant creates for the components: the source sets and their configurations (e.g.
     * `dbImplementation`), the component dependencies and the `arciphant.customizeComponent` extensions.
     */
    private fun GradleFunctionalModuleProjectConfig.applyComponentPlugins(moduleProject: Project) {
        module.components.mapNotNull { it.plugin }.distinct().forEach { it.applyTo(moduleProject) }
    }

    /**
     * Makes the `internal` declarations of the [friend] component visible to the given component. Like the
     * dependency itself (see [SourceSetDependencyFactory.addSourceSetDependency]), the association is mirrored
     * between the test fixtures source sets if both components have one. The test source set sees the internals of
     * the friend as well, since Kotlin associations are transitive (test → test fixtures → production → friend).
     */
    private fun associateFriend(
        kotlinAssociations: KotlinAssociations,
        sourceSets: ComponentSourceSets,
        friend: ComponentSourceSets,
    ) {
        kotlinAssociations.associate(sourceSets.production, friend.production)
        if (sourceSets.testFixtures != null && friend.testFixtures != null) {
            kotlinAssociations.associate(sourceSets.testFixtures, friend.testFixtures)
        }
    }

    private fun unexpectedComponentLayoutError(path: GradleProjectPath): Nothing =
        arciphantError("unexpected component project '${path.value}' in component layout '$SOURCE_SET'.")
}

private fun Project.addSourceSetComponentDependency(path: GradleProjectPath, componentName: String) {
    dependencies.add(
        IMPLEMENTATION.configurationName,
        projectDependency(path.value, componentName.apiElementsConfigurationName()),
    )
    dependencies.add(
        "runtimeOnly",
        projectDependency(path.value, componentName.runtimeElementsConfigurationName()),
    )
}
