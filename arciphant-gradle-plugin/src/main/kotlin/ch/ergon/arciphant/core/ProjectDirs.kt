package ch.ergon.arciphant.core

import ch.ergon.arciphant.util.verify
import java.io.File

internal fun List<GradleProjectConfig>.statedProjectDirs(): Map<GradleProjectPath, String> = flatMap { config ->
    listOf(
        // in the project layout, the module project is only included implicitly, as the parent of its components
        config.module.gradleProjectPath() to config.module.projectDir,
        config.path to config.projectDir,
    )
}.mapNotNull { (path, projectDir) -> projectDir?.let { path to it } }.toMap()

/** Compares the directories of all generated projects, also those that follow from the Gradle path. */
internal fun List<GradleProjectConfig>.verifyDistinctProjectDirs(rootDir: File) {
    val moduleNames = associate { it.module.gradleProjectPath() to it.module.reference.name }
    val statedProjectDirs = statedProjectDirs()
    flatMap { it.path.withParents() }
        .distinct()
        .groupBy { path ->
            val projectDir = statedProjectDirs[path]?.withUnifiedSeparators() ?: path.projectNames.joinToString("/")
            rootDir.resolveProjectDir(projectDir)
        }
        .forEach { (dir, paths) ->
            verify(paths.size == 1) {
                val (first, second) = paths
                val projects = if (first in moduleNames && second in moduleNames) {
                    "Modules '${moduleNames[first]}' and '${moduleNames[second]}'"
                } else {
                    "Projects '${first.value}' and '${second.value}'"
                }
                "$projects have the same project directory '${dir.relativeToOrSelf(rootDir).invariantSeparatorsPath}'."
            }
        }
}

private fun GradleProjectPath.withParents() =
    projectNames.indices.map { GradleProjectPath.of(projectNames.take(it + 1)) }

private fun String.withUnifiedSeparators() = replace('\\', '/')
