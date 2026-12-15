package ch.ergon.arciphant.core.sourceset

import org.gradle.api.Project
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE
import org.gradle.api.plugins.JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME

/**
 * Name of the configuration of a bundle module that resolves the runtime classpath with the jars of the component
 * source sets instead of their output directories, e.g. for Jib: `jib { configurationName = "runtimeClasspathJars" }`.
 */
internal const val RUNTIME_CLASSPATH_JARS = "runtimeClasspathJars"

/**
 * The runtime classpaths of a bundle module get the output directories of the component source sets (see
 * [requestOutputDirectories]), so that running (e.g. `bootRun` with Spring Boot DevTools) and packaging (e.g. `bootJar`)
 * work as before Arciphant provided jars of the component source sets. Only the additional [RUNTIME_CLASSPATH_JARS]
 * configuration gets their jars, which are therefore only built if this configuration is resolved.
 */
internal fun Project.configureBundleRuntimeClasspaths() {
    sourceSets().all { requestOutputDirectories(runtimeClasspathConfigurationName) }

    val runtimeClasspath = getConfiguration(RUNTIME_CLASSPATH_CONFIGURATION_NAME)
    configurations.resolvable(RUNTIME_CLASSPATH_JARS) {
        description = "Runtime classpath of the main source set with the jars of the component source sets " +
            "instead of their output directories (e.g. for Jib)."
        extendsFrom(getConfiguration(IMPLEMENTATION_CONFIGURATION_NAME), getConfiguration(RUNTIME_ONLY_CONFIGURATION_NAME))
        attributes.addAllLater(runtimeClasspath.attributes)
        attributes.attribute(LIBRARY_ELEMENTS_ATTRIBUTE, named<LibraryElements>(LibraryElements.JAR))
    }
}
