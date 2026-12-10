package ch.ergon.arciphant

import ch.ergon.arciphant.analyze.registerProjectDependenciesTask
import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.ComponentLayout.SOURCE_SET
import ch.ergon.arciphant.core.ProjectFolderCreator
import ch.ergon.arciphant.core.GlobalSettingsRepository
import ch.ergon.arciphant.core.ModuleRepository
import ch.ergon.arciphant.core.project.ProjectLayoutConfigurer
import ch.ergon.arciphant.core.sourceset.SourceSetLayoutConfigurer
import ch.ergon.arciphant.core.toProjectConfigs
import ch.ergon.arciphant.dsl.ArciphantDsl
import ch.ergon.arciphant.sca.registerValidatePackageStructureTask
import ch.ergon.arciphant.sca.validatedProjectsByPath
import org.gradle.api.initialization.Settings

class ArciphantSettingsPlugin {

    fun apply(settings: Settings) {
        with(settings) {
            val dsl = ArciphantDsl().also { extensions.add(ARCIPHANT_EXTENSION_NAME, it) }

            gradle.settingsEvaluated {
                val settings = GlobalSettingsRepository(dsl).load()
                val modules = ModuleRepository(dsl).load()
                val projectConfigs = modules.flatMap { it.toProjectConfigs(settings.componentLayout) }
                val packageStructureValidationSettings = dsl.packageStructureValidation.build()

                // create project folders that do not yet exist
                ProjectFolderCreator(settings, rootProject).createProjectFoldersIfNotExists(projectConfigs)

                // create project structure (during gradle initialization phase)
                projectConfigs.map { it.path }.forEach { include(it.value) }

                // apply plugins and add dependencies (during gradle configuration phase)
                when (settings.componentLayout) {
                    PROJECT -> {
                        val configurer = ProjectLayoutConfigurer(settings, projectConfigs)
                        // beforeEvaluate (instead of configuring directly in lifecycle.beforeProject) keeps the
                        // configuration after the root project's allprojects block and after the version catalog
                        // extension exists, which the component convention plugins rely on. Registering it on the
                        // project itself (instead of via gradle.allprojects) keeps it compatible with Isolated Projects.
                        gradle.lifecycle.beforeProject {
                            beforeEvaluate { configurer.configure(this) }
                        }
                    }

                    SOURCE_SET -> {
                        val configurer = SourceSetLayoutConfigurer(settings, projectConfigs)
                        gradle.lifecycle.beforeProject {
                            configurer.configure(this)
                        }
                    }
                }

                val validatedProjectsByPath = projectConfigs.validatedProjectsByPath(settings)
                gradle.lifecycle.beforeProject {
                    registerValidatePackageStructureTask(
                        packageStructureValidationSettings,
                        validatedProjectsByPath[path],
                    )
                }
            }

            gradle.projectsLoaded {
                rootProject.registerProjectDependenciesTask()
            }
        }

    }

    companion object {
        private const val ARCIPHANT_EXTENSION_NAME = "arciphant"
    }
}
