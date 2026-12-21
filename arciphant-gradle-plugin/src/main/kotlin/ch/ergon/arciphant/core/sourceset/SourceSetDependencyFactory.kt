package ch.ergon.arciphant.core.sourceset

import ch.ergon.arciphant.core.SourceSetComponentSettings
import ch.ergon.arciphant.core.model.Component
import ch.ergon.arciphant.core.model.DependencyType
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.tasks.SourceSet

class SourceSetDependencyFactory internal constructor(
    private val project: Project,
    private val settings: SourceSetComponentSettings,
) {

    internal fun addSourceSetDependency(type: DependencyType, sourceSet: SourceSet, dependency: SourceSet) {
        // through the consumable configuration, so that a bundle can get the jar of the dependency (see sourceSetDependency)
        doAddSourceSetDependency(type, sourceSet, dependency, project.sourceSetDependency(dependency))

        val sourceTestFixtures = sourceSet.testFixturesSourceSet()
        val dependencyTestFixtures = dependency.testFixturesSourceSet()
        if (sourceTestFixtures != null && dependencyTestFixtures != null) {
            // test fixtures are never packaged, so their output directories are sufficient
            doAddSourceSetDependency(type, sourceTestFixtures, dependencyTestFixtures, dependencyTestFixtures.output)
        }
    }

    private fun doAddSourceSetDependency(
        type: DependencyType,
        sourceSet: SourceSet,
        dependency: SourceSet,
        dependencyNotation: Any,
    ) {
        val dependencyConfiguration = project.dependencyConfiguration(sourceSet, type)
        dependencyConfiguration.extendsFrom(project.apiConfiguration(dependency))
        project.dependencies.add(dependencyConfiguration.name, dependencyNotation)
        project.extendRuntimeOnly(sourceSet, dependency)
    }

    /**
     * Adds a dependency on the given component of another module: the dependency on the target's
     * `…ApiElements` configuration plus the completing legs (see [completeComponentDependency]).
     */
    internal fun addComponentDependency(
        type: DependencyType,
        sourceSets: ComponentSourceSets,
        projectPath: String,
        component: Component,
    ) {
        project.dependencies.add(
            project.dependencyConfiguration(sourceSets.production, type).name,
            project.projectDependency(projectPath, component.reference.name.apiElementsConfigurationName()),
        )
        completeComponentDependency(type, sourceSets, projectPath, component)
    }

    /**
     * Adds the legs completing a component dependency: the matching `…RuntimeElements`
     * dependency in the source set's `runtimeOnly` configuration, and — if both the source and the target
     * component have a test fixtures source set — the mirrored dependency between the test fixtures source
     * sets. Used by [addComponentDependency] for the dependencies derived from the Arciphant
     * configuration, and by the [SourceSetLayoutComponentDependencyCompleter] for dependencies declared
     * with the `arciphant.component` notation in a `dependencies` block.
     */
    internal fun completeComponentDependency(
        type: DependencyType,
        sourceSets: ComponentSourceSets,
        projectPath: String,
        component: Component,
    ) {
        addRuntimeLeg(sourceSets.production, projectPath, component.reference.name)
        val sourceTestFixtures = sourceSets.testFixtures ?: return
        addTargetTestFixturesLegs(
            configuration = project.dependencyConfiguration(sourceTestFixtures, type),
            sourceSet = sourceTestFixtures,
            projectPath = projectPath,
            component = component,
        )
    }

    /**
     * Completes a component dependency declared in a configuration of a test fixtures or test source set (e.g.
     * `"domainTestFixturesImplementation"(arciphant.component(module = "exam", component = "api"))`): adds the matching
     * `…RuntimeElements` dependency and — if the target component has a test fixtures source set — the
     * dependency on the target's test fixtures, to the given [configuration] plus its runtime leg. Unlike
     * [completeComponentDependency], no production source set is involved: the production code of the source
     * component does not see the target.
     */
    internal fun completeTestComponentDependency(
        configuration: Configuration,
        sourceSet: SourceSet,
        projectPath: String,
        component: Component,
    ) {
        addRuntimeLeg(sourceSet, projectPath, component.reference.name)
        addTargetTestFixturesLegs(configuration, sourceSet, projectPath, component)
    }

    /**
     * Completes a component dependency declared in a project without components of its own (a bundle project or a
     * project not managed by Arciphant): adds only the matching `…RuntimeElements` dependency to the source set's
     * `runtimeOnly` configuration, no test fixtures.
     */
    internal fun completeRuntimeLeg(sourceSet: SourceSet, projectPath: String, component: Component) {
        addRuntimeLeg(sourceSet, projectPath, component.reference.name)
    }

    private fun addRuntimeLeg(sourceSet: SourceSet, projectPath: String, targetSourceSetName: String) {
        project.dependencies.add(
            sourceSet.runtimeOnlyConfigurationName,
            project.projectDependency(projectPath, targetSourceSetName.runtimeElementsConfigurationName()),
        )
    }

    private fun addTargetTestFixturesLegs(
        configuration: Configuration,
        sourceSet: SourceSet,
        projectPath: String,
        component: Component,
    ) {
        if (!(component.withTestFixturesSourceSet ?: settings.withTestFixturesSourceSet)) return
        val targetTestFixturesName = settings.testFixturesSourceSetName(component.reference.name)
        project.dependencies.add(
            configuration.name,
            project.projectDependency(projectPath, targetTestFixturesName.apiElementsConfigurationName()),
        )
        addRuntimeLeg(sourceSet, projectPath, targetTestFixturesName)
    }

    private fun SourceSet.testFixturesSourceSet(): SourceSet? =
        project.sourceSets().findByName(settings.testFixturesSourceSetName(name))
}
