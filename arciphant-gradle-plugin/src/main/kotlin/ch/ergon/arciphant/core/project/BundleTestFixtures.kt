package ch.ergon.arciphant.core.project

import ch.ergon.arciphant.core.GradlePluginIds.JAVA_TEST_FIXTURES
import ch.ergon.arciphant.core.GradleProjectPath
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME
import org.gradle.kotlin.dsl.project

/**
 * Name of the configuration of a component project that provides its test fixtures to the tests of bundle modules.
 */
internal const val BUNDLE_TEST_FIXTURES_ELEMENTS = "bundleTestFixturesElements"

/**
 * Creates the [BUNDLE_TEST_FIXTURES_ELEMENTS] configuration of a component project. It depends on the test fixtures
 * of the component as soon as the `java-test-fixtures` plugin is applied, and stays empty otherwise.
 *
 * A bundle depends on all components of its modules, but cannot know which of them have test fixtures: a
 * `testFixtures(project(…))` dependency on a component without test fixtures would fail, and looking at the plugins
 * of another project is not compatible with Isolated Projects. Every component project therefore provides this
 * configuration, so that the bundle can depend on it unconditionally (see [addBundleTestFixturesDependency]). The
 * test fixtures are a transitive dependency of the configuration, so the consumer still selects their variant
 * by its attributes (compile or runtime classpath). The configuration has its own capability, since the bundle also
 * depends on the production code of the component, which has the default capability of the project.
 */
internal fun Project.createBundleTestFixturesElements() {
    val project = this
    // lazy, since the build script of the component may set the group or version only later
    val capability = provider { "${project.group}:${project.name}-$BUNDLE_TEST_FIXTURES_CAPABILITY_SUFFIX:${project.version}" }
    configurations.create(BUNDLE_TEST_FIXTURES_ELEMENTS) {
        isCanBeConsumed = true
        isCanBeResolved = false
        description = "Test fixtures of this component (if any) for the tests of bundle modules."
        outgoing.capability(capability)
    }
    pluginManager.withPlugin(JAVA_TEST_FIXTURES) {
        dependencies.add(BUNDLE_TEST_FIXTURES_ELEMENTS, dependencies.testFixtures(dependencies.project(path)))
    }
}

/**
 * Gives the tests of a bundle the test fixtures of the given component project (if it has any).
 */
internal fun Project.addBundleTestFixturesDependency(componentProjectPath: GradleProjectPath) {
    dependencies.add(
        TEST_IMPLEMENTATION_CONFIGURATION_NAME,
        dependencies.project(path = componentProjectPath.value, configuration = BUNDLE_TEST_FIXTURES_ELEMENTS),
    )
}

private const val BUNDLE_TEST_FIXTURES_CAPABILITY_SUFFIX = "bundle-test-fixtures"
