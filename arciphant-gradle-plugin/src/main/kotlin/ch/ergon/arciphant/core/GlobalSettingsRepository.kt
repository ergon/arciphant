package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.ComponentLayout.SOURCE_SET
import ch.ergon.arciphant.core.SourceSetComponentSettings.Companion.DEFAULT_SETTINGS
import ch.ergon.arciphant.dsl.ArciphantDsl

internal class GlobalSettingsRepository(private val dsl: ArciphantDsl) {

    fun load(): GlobalSettings {
        validateComponentLayoutSpecificSettings()
        return GlobalSettings(
            disableProjectFolderCreation = dsl.disableProjectFolderCreation,
            componentLayout = dsl.componentLayout,
            projectComponentSettings = ProjectComponentSettings(
                disableQualifiedArchiveBaseName = dsl.disableQualifiedArchiveBaseName ?: false,
            ),
            sourceSetComponentSettings = SourceSetComponentSettings(
                withTestSourceSet = dsl.withTestSourceSet ?: DEFAULT_SETTINGS.withTestSourceSet,
                withTestFixturesSourceSet = dsl.withTestFixturesSourceSet ?: DEFAULT_SETTINGS.withTestFixturesSourceSet,
                testSourceSetName = dsl.testSourceSetName ?: DEFAULT_SETTINGS.testSourceSetName,
                testFixturesSourceSetName = dsl.testFixturesSourceSetName ?: DEFAULT_SETTINGS.testFixturesSourceSetName,
            ),
        )
    }

    private fun validateComponentLayoutSpecificSettings() {
        when (dsl.componentLayout) {
            PROJECT -> {
                PROJECT.verifyConfigNotPresent(dsl.withTestSourceSet, dsl::withTestSourceSet)
                PROJECT.verifyConfigNotPresent(dsl.withTestFixturesSourceSet, dsl::withTestFixturesSourceSet)
                PROJECT.verifyConfigNotPresent(dsl.testSourceSetName, dsl::testSourceSetName)
                PROJECT.verifyConfigNotPresent(dsl.testFixturesSourceSetName, dsl::testFixturesSourceSetName)
            }

            SOURCE_SET -> {
                SOURCE_SET.verifyConfigNotPresent(dsl.disableQualifiedArchiveBaseName, dsl::disableQualifiedArchiveBaseName)
            }
        }
    }

}
