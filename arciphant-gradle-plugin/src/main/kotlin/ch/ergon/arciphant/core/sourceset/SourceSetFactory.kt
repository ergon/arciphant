package ch.ergon.arciphant.core.sourceset

import ch.ergon.arciphant.core.GradlePluginIds.IDEA
import ch.ergon.arciphant.core.GradlePluginIds.JAVA
import ch.ergon.arciphant.core.GradlePluginIds.KOTLIN_JVM
import ch.ergon.arciphant.core.SourceSetComponentSettings
import ch.ergon.arciphant.core.KotlinAssociations
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.testing.Test
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.plugins.ide.idea.model.IdeaModel

internal class SourceSetFactory(
    private val project: Project,
    private val kotlinAssociations: KotlinAssociations = KotlinAssociations(project),
) {

    fun createComponent(
        name: String,
        settings: SourceSetComponentSettings,
        withTestSourceSet: Boolean? = null,
        withTestFixturesSourceSet: Boolean? = null,
    ): ComponentSourceSets {
        val sourceSets = project.sourceSets()
        val production = sourceSets.create(name)
        createOrReuseApiConfiguration(production)

        val testFixtures = if (withTestFixturesSourceSet ?: settings.withTestFixturesSourceSet) {
            sourceSets.create(settings.testFixturesSourceSetName(name)).also {
                createOrReuseApiConfiguration(it)
                associateAsApi(it, production)
            }
        } else {
            null
        }

        val test = if (withTestSourceSet ?: settings.withTestSourceSet) {
            sourceSets.create(settings.testSourceSetName(name)).also {
                associate(it, testFixtures ?: production)
                registerTestTask(it)
            }
        } else {
            null
        }

        createConsumableConfigurations(production)
        testFixtures?.let { createConsumableConfigurations(it) }

        extendSharedConfigurations(production, testFixtures, test)
        attachToLifecycleTasks(production, testFixtures, test)
        markAsTestSources(testFixtures, test)

        return ComponentSourceSets(production, testFixtures, test)
    }

    private fun createConsumableConfigurations(sourceSet: SourceSet) {
        val apiElements = createConsumableConfiguration(
            name = sourceSet.name.apiElementsConfigurationName(),
            description = "API elements of the '${sourceSet.name}' source set.",
            superConfigurations = listOf(sourceSet.apiConfiguration()),
        )
        val runtimeElements = createConsumableConfiguration(
            name = sourceSet.name.runtimeElementsConfigurationName(),
            description = "Runtime elements of the '${sourceSet.name}' source set.",
            superConfigurations = runtimeConfigurations(sourceSet),
        )
        listOf(apiElements, runtimeElements).forEach { project.dependencies.add(it.name, sourceSet.output) }
    }

    private fun createConsumableConfiguration(
        name: String,
        description: String,
        superConfigurations: List<Configuration>
    ): Configuration {
        return project.configurations.create(name) {
            isCanBeConsumed = true
            isCanBeResolved = false
            this.description = description
            extendsFrom(*superConfigurations.toTypedArray())
        }
    }

    private fun extendSharedConfigurations(production: SourceSet, testFixtures: SourceSet?, test: SourceSet?) {
        project.extendSharedProductionConfigurations(production)
        testFixtures?.let { project.extendSharedTestFixturesConfigurations(it) }
        test?.let { project.extendSharedTestConfigurations(it) }
    }

    private fun associate(sourceSet: SourceSet, dependency: SourceSet) {
        val implementation = sourceSet.implementationConfiguration()
        implementation.extendsFrom(dependency.implementationConfiguration())
        project.dependencies.add(implementation.name, dependency.output)
        extendRuntimeOnly(sourceSet, dependency)
        kotlinAssociations.associate(sourceSet, dependency)
    }

    /**
     * Associates the test fixtures with their production source set like [associate], but exposes the production
     * classes and api dependencies through the api of the test fixtures — like the `java-test-fixtures` plugin does
     * with `testFixturesApi(project)`. A consumer of the test fixtures (e.g. the test fixtures of another module)
     * can therefore also compile against the production classes that the test fixtures use in their signatures.
     */
    private fun associateAsApi(testFixtures: SourceSet, production: SourceSet) {
        testFixtures.implementationConfiguration().extendsFrom(production.implementationConfiguration())
        val api = testFixtures.apiConfiguration()
        api.extendsFrom(production.apiConfiguration())
        project.dependencies.add(api.name, production.output)
        extendRuntimeOnly(testFixtures, production)
        kotlinAssociations.associate(testFixtures, production)
    }

    private fun registerTestTask(testSourceSet: SourceSet) {
        val testTask = project.tasks.register(testSourceSet.name, Test::class.java) {
            description = "Runs the tests of the '${testSourceSet.name}' source set."
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            testClassesDirs = testSourceSet.output.classesDirs
            classpath = testSourceSet.runtimeClasspath
        }
        project.tasks.named("test").configure { dependsOn(testTask) }
    }

    private fun attachToLifecycleTasks(production: SourceSet, testFixtures: SourceSet?, test: SourceSet?) {
        attachToLifecycleTask(JavaPlugin.CLASSES_TASK_NAME, production)
        attachToCompileTasks(SourceSet.MAIN_SOURCE_SET_NAME, production)
        listOfNotNull(testFixtures, test).forEach {
            attachToLifecycleTask(JavaPlugin.TEST_CLASSES_TASK_NAME, it)
            attachToCompileTasks(SourceSet.TEST_SOURCE_SET_NAME, it)
        }
    }

    private fun attachToLifecycleTask(lifecycleTaskName: String, sourceSet: SourceSet) {
        project.tasks.named(lifecycleTaskName).configure { dependsOn(sourceSet.classesTaskName) }
    }

    /**
     * Makes the compile tasks of the default source set ('compileJava'/'compileTestJava' and
     * 'compileKotlin'/'compileTestKotlin') depend on the component source set's compile tasks, so that these familiar
     * entry points compile the component sources even though the default source sets are usually empty in the source
     * set layout.
     */
    private fun attachToCompileTasks(defaultSourceSetName: String, sourceSet: SourceSet) {
        attachToJavaCompileTask(defaultSourceSetName, sourceSet)
        attachToKotlinCompileTask(defaultSourceSetName, sourceSet)
    }

    private fun attachToJavaCompileTask(defaultSourceSetName: String, sourceSet: SourceSet) {
        project.pluginManager.withPlugin(JAVA) {
            val compileTaskName = project.sourceSets().getByName(defaultSourceSetName).compileJavaTaskName
            project.tasks.named(compileTaskName).configure { dependsOn(sourceSet.compileJavaTaskName) }
        }
    }

    /**
     * The lazy 'matching' lookup is required because the Kotlin compile tasks may not be registered yet when the
     * Kotlin plugin callback fires (see [KotlinAssociations]).
     */
    private fun attachToKotlinCompileTask(defaultSourceSetName: String, sourceSet: SourceSet) {
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            val compileTaskName = project.sourceSets().getByName(defaultSourceSetName).getKotlinCompileTaskName()
            project.tasks.matching { it.name == compileTaskName }.configureEach {
                dependsOn(sourceSet.getKotlinCompileTaskName())
            }
        }
    }

    private fun SourceSet.getKotlinCompileTaskName() = getCompileTaskName("kotlin")

    private fun markAsTestSources(vararg sourceSets: SourceSet?) {
        project.pluginManager.withPlugin(IDEA) {
            val testSources = project.extensions.getByType(IdeaModel::class.java).module.testSources
            // resolved lazily, so that later source directory customizations are still reflected
            sourceSets.filterNotNull().forEach { sourceSet ->
                testSources.from(project.provider { sourceSet.allSource.srcDirs })
            }
        }
    }

    private fun createOrReuseApiConfiguration(sourceSet: SourceSet): Configuration {
        return project.configurations.maybeCreate(sourceSet.apiConfigurationName).apply {
            isCanBeConsumed = false
            isCanBeResolved = false
            description = "API dependencies for the '${sourceSet.name}' source set."
            sourceSet.implementationConfiguration().extendsFrom(this)
        }
    }

    private fun runtimeConfigurations(sourceSet: SourceSet): List<Configuration> =
        project.runtimeConfigurations(sourceSet)

    private fun extendRuntimeOnly(sourceSet: SourceSet, dependency: SourceSet) =
        project.extendRuntimeOnly(sourceSet, dependency)

    private fun SourceSet.apiConfiguration() = getConfiguration(apiConfigurationName)
    private fun SourceSet.implementationConfiguration() = getConfiguration(implementationConfigurationName)

    private fun getConfiguration(configurationName: String) = project.getConfiguration(configurationName)
}

internal data class ComponentSourceSets(
    val production: SourceSet,
    val testFixtures: SourceSet?,
    val test: SourceSet?,
)
