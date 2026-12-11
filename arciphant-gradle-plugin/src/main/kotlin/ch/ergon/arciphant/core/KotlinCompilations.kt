package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.GradlePluginIds.KOTLIN_JVM
import org.gradle.api.NamedDomainObjectCollection
import org.gradle.api.Project
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.SourceSet
import org.gradle.plugins.ide.idea.model.IdeaModel
import java.io.File

/**
 * The Kotlin compilation associations of the source sets of one project: an associated source set may access the
 * `internal` declarations of the source sets it is associated with (directly or transitively).
 *
 * Besides associating the Kotlin compilations, the associations are recorded, so that the friend paths for building
 * with IntelliJ IDEA can be derived from them (see [addIntellijBuildFriendPaths]).
 */
internal class KotlinAssociations(private val project: Project) {

    private val associations = mutableMapOf<SourceSet, MutableSet<SourceSet>>()

    fun associate(sourceSet: SourceSet, dependency: SourceSet) {
        val isFirstAssociation = sourceSet !in associations
        associations.getOrPut(sourceSet) { linkedSetOf() }.add(dependency)
        project.associateKotlinCompilations(sourceSet, dependency)
        if (isFirstAssociation) {
            // evaluated lazily, so that associations added later are reflected as well
            project.addIntellijBuildFriendPaths(sourceSet) { friendsOf(sourceSet) }
        }
    }

    /**
     * All source sets (direct and transitive) whose `internal` declarations are visible to [sourceSet].
     */
    fun friendsOf(sourceSet: SourceSet): List<SourceSet> {
        val friends = linkedSetOf<SourceSet>()
        val pending = ArrayDeque(associations[sourceSet].orEmpty())
        while (pending.isNotEmpty()) {
            val friend = pending.removeFirst()
            if (friend != sourceSet && friends.add(friend)) pending.addAll(associations[friend].orEmpty())
        }
        return friends.toList()
    }
}

/**
 * Associates the Kotlin compilations of two source sets, which is the Kotlin equivalent of the classpath association
 * done for the java source sets. Reflection is required because the Kotlin Gradle Plugin is not on the compile
 * classpath of this plugin: depending on it would force a Kotlin plugin version on every consumer.
 *
 * The association is fully reactive: the source sets may be created while the Kotlin plugin is still being applied
 * (it applies 'java' itself, which triggers the arciphant config), in which case the compilations for them are only
 * created later during the Kotlin plugin application.
 */
private fun Project.associateKotlinCompilations(sourceSet: SourceSet, dependency: SourceSet) {
    pluginManager.withPlugin(KOTLIN_JVM) {
        try {
            val compilations = kotlinCompilations()
            compilations.whenPresent(sourceSet.name) { sourceCompilation ->
                compilations.whenPresent(dependency.name) { dependencyCompilation ->
                    sourceCompilation.invokeAssociateWith(dependencyCompilation)
                }
            }
        } catch (exception: Exception) {
            throw IllegalStateException(
                "Arciphant could not associate Kotlin compilations '${sourceSet.name}' and '${dependency.name}' in project '$path'.",
                exception,
            )
        }
    }
}

/**
 * Workaround for building with IntelliJ IDEA itself (JPS, i.e. 'Build and run using: IntelliJ IDEA' instead of Gradle):
 * JPS ignores associated Kotlin compilations and only treats the output of 'main' as friend of 'test', so accessing
 * `internal` declarations of [friends] fails there (see KTIJ-31881), although the IDE editor and the Gradle build accept
 * it.
 *
 * JPS passes the compiler arguments stored in the Kotlin facet to the compiler, and the facet is populated from the
 * compiler arguments that the Kotlin Gradle plugin resolves for the IDE during the Gradle sync. These do not contain the
 * friend paths of the compile task, but they do contain the free compiler arguments. Therefore, an explicit
 * `-Xfriend-paths` argument with the IntelliJ output directories of the friends is added to the free compiler arguments,
 * but only during an IntelliJ sync (system property `idea.sync.active`): in a regular Gradle build, it would replace the
 * friend paths computed by the Kotlin Gradle plugin.
 *
 * In contrast to the Gradle friend paths, the associations are not transitive here, so [friends] must return all
 * source sets (direct and transitive) whose internals are visible to [sourceSet].
 */
private fun Project.addIntellijBuildFriendPaths(sourceSet: SourceSet, friends: () -> List<SourceSet>) {
    pluginManager.withPlugin(KOTLIN_JVM) {
        val isIntellijSync = providers.systemProperty(IDEA_SYNC_ACTIVE_PROPERTY).map { it.toBoolean() }.getOrElse(false)
        if (!isIntellijSync) return@withPlugin

        val compileTaskName = sourceSet.getCompileTaskName("kotlin")
        val friendPathsArgument = provider {
            val friendDirs = friends().flatMap { intellijOutputDirs(it) }.distinct()
            listOf("-Xfriend-paths=" + friendDirs.joinToString(",") { it.absolutePath })
        }
        // lazy lookup, because the Kotlin compile tasks may not be registered yet (see above)
        tasks.matching { it.name == compileTaskName }.configureEach {
            @Suppress("UNCHECKED_CAST")
            val freeCompilerArgs = invokeGetter("getCompilerOptions").invokeGetter("getFreeCompilerArgs") as ListProperty<String>
            freeCompilerArgs.addAll(friendPathsArgument)
        }
    }
}

private const val IDEA_SYNC_ACTIVE_PROPERTY = "idea.sync.active"

/**
 * Possible output directories of a source set when building with IntelliJ IDEA (JPS), as defined by the Gradle import
 * of IntelliJ (see `GradleSourceSetModelBuilder` in intellij-community):
 * - by default, all production source sets of a project share `out/production/classes` and all source sets marked as
 *   test sources share `out/test/classes`
 * - with the system property `idea.resolveSourceSetDependencies`, every source set has its own `out/<name>/classes`
 * - output directories configured with the `idea` plugin (`idea.module.outputDir`/`testOutputDir`) take precedence
 *
 * Since it depends on the IntelliJ settings which one is used, all of them are returned. As a consequence, JPS may treat
 * other source sets of the same project as friends as well, which is acceptable for this workaround.
 */
private fun Project.intellijOutputDirs(sourceSet: SourceSet): List<File> {
    val outputName = when (sourceSet.name) {
        SourceSet.MAIN_SOURCE_SET_NAME -> "production"
        SourceSet.TEST_SOURCE_SET_NAME -> "test"
        else -> sourceSet.name
    }
    val ideaOutputDirs = extensions.findByType(IdeaModel::class.java)?.module?.let { listOfNotNull(it.outputDir, it.testOutputDir) }
    return listOf("production", "test", outputName).distinct().map { projectDir.resolve("out/$it/classes") } +
            ideaOutputDirs.orEmpty()
}

private fun NamedDomainObjectCollection<Any>.whenPresent(name: String, action: (Any) -> Unit) {
    val existing = findByName(name)
    if (existing != null) {
        action(existing)
    } else {
        whenObjectAdded {
            if (namer.determineName(this) == name) action(this)
        }
    }
}

private fun Any.invokeAssociateWith(dependencyCompilation: Any) {
    javaClass.methods
        .first { method ->
            method.name == "associateWith" &&
                    method.parameterCount == 1 &&
                    method.parameterTypes.single().isInstance(dependencyCompilation)
        }
        .invoke(this, dependencyCompilation)
}

@Suppress("UNCHECKED_CAST")
private fun Project.kotlinCompilations(): NamedDomainObjectCollection<Any> {
    val kotlinExtension = extensions.getByName("kotlin")
    val target = kotlinExtension.invokeGetter("getTarget")
    return target.invokeGetter("getCompilations") as NamedDomainObjectCollection<Any>
}

private fun Any.invokeGetter(name: String): Any =
    javaClass.methods.first { it.name == name && it.parameterCount == 0 }.invoke(this)
