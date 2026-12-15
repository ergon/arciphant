package ch.ergon.arciphant.core.sourceset

import ch.ergon.arciphant.core.model.DependencyType
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.util.arciphantPreconditionError
import org.gradle.api.Named
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.kotlin.dsl.project

internal fun Project.apiConfiguration(sourceSet: SourceSet) = getConfiguration(sourceSet.apiConfigurationName)
internal fun Project.implementationConfiguration(sourceSet: SourceSet) =
    getConfiguration(sourceSet.implementationConfigurationName)

internal fun Project.runtimeConfiguration(sourceSet: SourceSet) =
    getConfiguration(sourceSet.runtimeOnlyConfigurationName)

internal fun Project.dependencyConfiguration(sourceSet: SourceSet, type: DependencyType) = when (type) {
    API -> apiConfiguration(sourceSet)
    IMPLEMENTATION -> implementationConfiguration(sourceSet)
}

internal fun Project.runtimeConfigurations(sourceSet: SourceSet): List<Configuration> = listOf(
    implementationConfiguration(sourceSet),
    runtimeConfiguration(sourceSet),
)

internal fun Project.extendRuntimeOnly(sourceSet: SourceSet, dependency: SourceSet) {
    val runtimeConfiguration = runtimeConfiguration(sourceSet)
    runtimeConfigurations(dependency).forEach { runtimeConfiguration.extendsFrom(it) }
}

internal fun Project.projectDependency(projectPath: String, targetConfiguration: String): ProjectDependency {
    return dependencies.project(projectPath, targetConfiguration)
}

/**
 * Dependency on another production source set of the same project through its consumable `…ApiElements`
 * configuration instead of its output directories: a dependency on files is passed on to every consumer as it is,
 * whereas this dependency lets the consumer select the variant, e.g. the jar (see [RUNTIME_CLASSPATH_JARS]).
 */
internal fun Project.sourceSetDependency(sourceSet: SourceSet): ProjectDependency =
    projectDependency(path, sourceSet.name.apiElementsConfigurationName())

internal fun Project.sourceSets(): SourceSetContainer =
    extensions.findByType(SourceSetContainer::class.java) ?: noJvmPluginError()

internal fun Project.noJvmPluginError(): Nothing =
    arciphantPreconditionError("cannot access source sets in project '$path' because no compatible JVM plugin has been applied.")

internal fun Project.getConfiguration(configurationName: String): Configuration =
    configurations.getByName(configurationName)

internal fun String.apiElementsConfigurationName() = "${this}ApiElements"
internal fun String.runtimeElementsConfigurationName() = "${this}RuntimeElements"

internal inline fun <reified T : Named> Project.named(name: String): T = objects.named(T::class.java, name)

/**
 * Lets the given runtime classpath get the output directories of component source sets, as before Arciphant provided
 * jars of them: running and testing need no jars, and a jar next to the output directories of the same source set
 * (Kotlin adds the output directories of associated compilations, e.g. production → test fixtures) would put every
 * class and resource twice on the classpath (e.g. Flyway then finds every migration twice). External jars are still
 * accepted.
 */
internal fun Project.requestOutputDirectories(runtimeClasspathConfigurationName: String) {
    getConfiguration(runtimeClasspathConfigurationName).attributes
        .attribute(LIBRARY_ELEMENTS_ATTRIBUTE, named<LibraryElements>(LibraryElements.CLASSES_AND_RESOURCES))
}
