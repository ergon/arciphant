package ch.ergon.arciphant.core.project

import ch.ergon.arciphant.core.ComponentDependencyFactory
import ch.ergon.arciphant.core.ComponentDependencyRegistry
import ch.ergon.arciphant.core.GradlePluginIds.JAVA_TEST_FIXTURES
import ch.ergon.arciphant.core.addTestFixturesDependency
import ch.ergon.arciphant.core.gradleProjectPath
import ch.ergon.arciphant.core.model.Component
import ch.ergon.arciphant.core.model.DependencyType
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.core.model.FunctionalModule
import ch.ergon.arciphant.core.verifyExposure
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.kotlin.dsl.project

/**
 * The component dependency factory of the project layout: creates a project dependency on the target
 * component's Gradle project.
 */
internal fun Project.projectLayoutComponentDependency() = ComponentDependencyFactory { module, component ->
    dependencies.project(module.gradleProjectPath(component.reference).value)
}

/**
 * Completes component dependencies of the project layout.
 *
 * A declaration like `"api"(arciphant.component(module = "exam", component = "api"))` puts a single project
 * dependency on the target component's Gradle project into the `api` configuration. Compile and runtime
 * classpath resolve correctly through Gradle's variant selection, so unlike in the source set component
 * layout no runtime leg is needed. What is missing is the test fixtures dependency
 * (`testFixtures(project(":exam:api"))`), which the notation itself cannot add because it does not know
 * which configuration it is assigned to.
 *
 * This completer therefore registers a hook on the `api` and `implementation` configuration — the hooked
 * configuration determines the test fixtures scope (`testFixturesApi` or `testFixturesImplementation`,
 * for implementation dependencies additionally `testImplementation`). The test fixtures dependency is
 * added once the `java-test-fixtures` plugin is applied. Only dependencies known to the
 * [ComponentDependencyRegistry] (i.e. created by the `arciphant.component` notation) are completed; hand-written
 * project dependencies are left untouched.
 *
 * A dependency in the `api` or `implementation` configuration on a component that is not exposed to the component of
 * the project is rejected.
 *
 * Note: the completion only triggers for eagerly added dependencies. Lazily added dependencies
 * (`addLater`) are realized during dependency resolution, when other configurations can no longer
 * be modified.
 */
internal class ProjectLayoutComponentDependencyCompleter(
    private val project: Project,
    private val registry: ComponentDependencyRegistry,
    private val sourceModule: FunctionalModule?, // null in a project without components
    private val sourceComponent: Component?, // null in a project without components
) {

    fun register() {
        register(API)
        register(IMPLEMENTATION)
        registerTest(TEST_FIXTURES_API, additionalConfigurationName = null)
        registerTest(TEST_FIXTURES_IMPLEMENTATION, additionalConfigurationName = TEST_IMPLEMENTATION)
        registerTest(TEST_IMPLEMENTATION, additionalConfigurationName = null)
    }

    private fun register(type: DependencyType) {
        // lazy lookup: the 'api' and 'implementation' configurations only exist once a JVM plugin is applied
        project.configurations.matching { it.name == type.configurationName }.all {
            dependencies.whenObjectAdded {
                if (this is ProjectDependency) complete(type, this)
            }
        }
    }

    /**
     * A component dependency declared in a test fixtures or test configuration is completed with the dependency on
     * the target's test fixtures in the same configuration (for `testFixturesImplementation` additionally in
     * `testImplementation`, as for the mirrored implementation dependencies). The production code does not see the
     * target.
     */
    private fun registerTest(configurationName: String, additionalConfigurationName: String?) {
        // lazy lookup: the 'testFixtures…' configurations only exist once the java-test-fixtures plugin is applied
        project.configurations.matching { it.name == configurationName }.all {
            dependencies.whenObjectAdded {
                if (this is ProjectDependency) {
                    completeTest(this, listOfNotNull(configurationName, additionalConfigurationName))
                }
            }
        }
    }

    private fun complete(type: DependencyType, dependency: ProjectDependency) {
        val target = registry.findTarget(dependency) ?: return
        verifyExposure(sourceModule, sourceComponent, target)
        project.addTestFixturesDependency(type, dependency.path)
    }

    private fun completeTest(dependency: ProjectDependency, configurationNames: List<String>) {
        registry.findTarget(dependency) ?: return
        project.pluginManager.withPlugin(JAVA_TEST_FIXTURES) {
            val dependencies = project.dependencies
            configurationNames.forEach { dependencies.add(it, dependencies.testFixtures(dependencies.project(dependency.path))) }
        }
    }

    private companion object {
        const val TEST_FIXTURES_API = "testFixturesApi"
        const val TEST_FIXTURES_IMPLEMENTATION = "testFixturesImplementation"
        const val TEST_IMPLEMENTATION = "testImplementation"
    }
}
