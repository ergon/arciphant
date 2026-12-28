package ch.ergon.arciphant.core.sourceset

import ch.ergon.arciphant.core.ComponentDependencyFactory
import ch.ergon.arciphant.core.ComponentDependencyRegistry
import ch.ergon.arciphant.core.gradleProjectPath
import ch.ergon.arciphant.core.model.DependencyType
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.core.model.FunctionalModule
import ch.ergon.arciphant.core.model.getComponent
import ch.ergon.arciphant.core.verifyExposure
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.tasks.SourceSet

/**
 * The component dependency factory of the source set layout: creates a project dependency on the target
 * component's `…ApiElements` configuration.
 */
internal fun Project.sourceSetLayoutComponentDependency() = ComponentDependencyFactory { module, component ->
    projectDependency(module.gradleProjectPath().value, component.reference.name.apiElementsConfigurationName())
}

/**
 * Completes component dependencies of the source set component layout that are declared in a `dependencies` block.
 *
 * A declaration like `"domainApi"(arciphant.component(module = "exam", component = "api"))` puts a single project
 * dependency on the target component's `…ApiElements` configuration into the `domainApi` configuration.
 * That alone is not enough:
 *
 * - The notation addresses a named target configuration, so Gradle's variant selection does not apply —
 *   every classpath resolves the same `…ApiElements` configuration, which only exposes the target's
 *   classes and api dependencies. The target's runtime dependencies are exposed through its
 *   `…RuntimeElements` configuration, so a second dependency must be added to the source set's
 *   `runtimeOnly` configuration.
 * - If both the source and the target component have a test fixtures source set, the dependency must be
 *   mirrored between them (with the same api/implementation semantics, plus the runtime leg).
 *
 * The notation itself cannot add these legs because it does not know which configuration it is assigned
 * to. This completer therefore registers a hook on the `api` and `implementation` configuration of every
 * component source set — the hooked configuration determines the source set and the dependency type of
 * the legs, which are added through [SourceSetDependencyFactory.completeComponentDependency]. Only
 * dependencies known to the [ComponentDependencyRegistry] (i.e. created by the `arciphant.component` notation,
 * which also carries the resolved target component) are completed; hand-written project dependencies are
 * left untouched, and the dependencies Arciphant derives from its configuration add their legs directly
 * through [SourceSetDependencyFactory.addComponentDependency].
 *
 * A component dependency can also be declared in a configuration of a test fixtures source set (`api` and
 * `implementation`) or a test source set (`implementation`), e.g.
 * `"domainTestFixturesImplementation"(arciphant.component(module = "exam", component = "api"))`. It is then completed with
 * the runtime leg and the dependency on the target's test fixtures (see
 * [SourceSetDependencyFactory.completeTestComponentDependency]), but without touching the production source set:
 * only the test code of the source component sees the target.
 *
 * A dependency in the `api` or `implementation` configuration of a component on a component that is not exposed to it
 * is rejected.
 *
 * In a project without components of its own, i.e. a bundle project or a project not managed by Arciphant (see
 * [registerProjectWithoutComponents]), a component dependency declared in the `api` or `implementation`
 * configuration of any source set (e.g. `implementation` or `testImplementation`) is only completed with the runtime
 * leg. Test fixtures are not linked there.
 *
 * Note: the completion only triggers for eagerly added dependencies. Lazily added dependencies
 * (`addLater`) are realized during dependency resolution, when other configurations can no longer
 * be modified.
 */
internal class SourceSetLayoutComponentDependencyCompleter(
    private val project: Project,
    private val registry: ComponentDependencyRegistry,
    private val sourceModule: FunctionalModule?, // null in a project without components
    private val dependencyFactory: SourceSetDependencyFactory,
) {

    fun register(sourceSets: ComponentSourceSets) {
        register(API, sourceSets)
        register(IMPLEMENTATION, sourceSets)
        sourceSets.testFixtures?.let { testFixtures ->
            registerTest(project.apiConfiguration(testFixtures), testFixtures)
            registerTest(project.implementationConfiguration(testFixtures), testFixtures)
        }
        sourceSets.test?.let { test ->
            registerTest(project.implementationConfiguration(test), test)
        }
    }

    /**
     * Registers the completion in a project without components of its own, for all of its source sets. The
     * configurations are looked up lazily, since the `api` configurations only exist with the `java-library` plugin
     * (or the `java-test-fixtures` plugin for the test fixtures source set).
     */
    fun registerProjectWithoutComponents() {
        project.sourceSets().all {
            val sourceSet = this
            val configurationNames = setOf(sourceSet.apiConfigurationName, sourceSet.implementationConfigurationName)
            project.configurations.matching { it.name in configurationNames }.all {
                dependencies.whenObjectAdded {
                    if (this is ProjectDependency) completeWithoutComponents(sourceSet, this)
                }
            }
        }
    }

    private fun register(type: DependencyType, sourceSets: ComponentSourceSets) {
        project.dependencyConfiguration(sourceSets.production, type).dependencies.whenObjectAdded {
            if (this is ProjectDependency) complete(type, this, sourceSets)
        }
    }

    private fun registerTest(configuration: Configuration, sourceSet: SourceSet) {
        configuration.dependencies.whenObjectAdded {
            if (this is ProjectDependency) completeTest(configuration, sourceSet, this)
        }
    }

    private fun complete(type: DependencyType, dependency: ProjectDependency, sourceSets: ComponentSourceSets) {
        val target = registry.findTarget(dependency) ?: return
        val sourceComponent = sourceModule?.getComponent(sourceSets.production.name)
        verifyExposure(sourceModule, sourceComponent, target)
        dependencyFactory.completeComponentDependency(type, sourceSets, dependency.path, target.component)
    }

    private fun completeWithoutComponents(sourceSet: SourceSet, dependency: ProjectDependency) {
        val target = registry.findTarget(dependency)?.component ?: return
        dependencyFactory.completeRuntimeLeg(sourceSet, dependency.path, target)
    }

    private fun completeTest(configuration: Configuration, sourceSet: SourceSet, dependency: ProjectDependency) {
        val target = registry.findTarget(dependency)?.component ?: return
        dependencyFactory.completeTestComponentDependency(configuration, sourceSet, dependency.path, target)
    }
}
