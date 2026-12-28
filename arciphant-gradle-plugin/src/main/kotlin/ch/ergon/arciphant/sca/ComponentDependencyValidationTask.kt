package ch.ergon.arciphant.sca

import ch.ergon.arciphant.core.ComponentLayout
import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.ComponentLayout.SOURCE_SET
import ch.ergon.arciphant.core.GlobalSettings
import ch.ergon.arciphant.core.GradleBundleModuleProjectConfig
import ch.ergon.arciphant.core.GradleComponentProjectConfig
import ch.ergon.arciphant.core.GradleFunctionalModuleProjectConfig
import ch.ergon.arciphant.core.GradleProjectConfig
import ch.ergon.arciphant.core.exposureViolation
import ch.ergon.arciphant.core.model.Component
import ch.ergon.arciphant.core.model.ComponentReference
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.FunctionalModule
import ch.ergon.arciphant.core.model.ModuleReference
import ch.ergon.arciphant.core.sourceset.apiElementsConfigurationName
import ch.ergon.arciphant.core.sourceset.runtimeElementsConfigurationName
import ch.ergon.arciphant.util.SimpleTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.plugins.JavaPlugin.API_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.COMPILE_ONLY_API_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME
import org.gradle.api.plugins.JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskAction
import org.gradle.language.base.plugins.LifecycleBasePlugin.VERIFICATION_GROUP
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.io.Serializable

internal object HiddenComponentDependencyRule : ReportedRule {
    override val id = "HiddenComponentDependency"
    override val shortDescription = "A component depends on a component of another module that is not exposed."
}

/** A dependency on a component of another module that is not exposed, declared in the build file [file]. */
internal data class HiddenComponentDependencyViolation(
    override val message: String,
    override val file: File,
) : ReportedViolation {
    override val ruleId: String get() = HiddenComponentDependencyRule.id
    override val line: Int get() = 1
    override val fingerprintDetail: String get() = message
}

/** A project dependency in a production configuration, as declared in the build. */
internal data class DeclaredProjectDependency(
    val configurationName: String,
    /** Null if all components of the module share the configuration. */
    val sourceComponentName: String?,
    val targetProjectPath: String,
    val targetConfigurationName: String?,
) : Serializable

/** Plain data to find the component behind a project dependency; the task must not hold the module model. */
internal data class ComponentLookup(
    val componentLayout: ComponentLayout,
    val projectsByPath: Map<String, ComponentProject>,
) : Serializable

/** A project with components: all components of its module (source set layout) or exactly one (project layout). */
internal data class ComponentProject(
    val module: ModuleKey,
    val usedLibraries: List<ModuleKey>,
    val components: List<ComponentData>,
) : Serializable

internal data class ModuleKey(val parentProjectPath: List<String>, val name: String) : Serializable

internal data class ComponentData(val name: String, val exposed: Boolean) : Serializable

/**
 * Validates that no component depends on a component of another module that is not exposed. It checks every project
 * dependency declared in a production configuration, however it was declared.
 *
 * The violations are written to a SARIF report ([sarifReport]) and a GitLab Code Quality report
 * ([codeQualityReport]), also when the validation fails.
 */
@DisableCachingByDefault(because = "The task validates declared dependencies; its only outputs are reports.")
internal abstract class ComponentDependencyValidationTask : SimpleTask() {

    @get:Input
    abstract val declaredDependencies: ListProperty<DeclaredProjectDependency>

    @get:Input
    abstract val componentLookup: Property<ComponentLookup>

    /** The build file of the project, as location of the violations; it may not exist. */
    @get:Internal
    abstract val buildFile: RegularFileProperty

    /** The root project directory; the file locations in the SARIF report are relative to it. */
    @get:Internal
    abstract val reportBaseDirectory: DirectoryProperty

    @get:OutputFile
    abstract val sarifReport: RegularFileProperty

    /** The repository root; the file paths in the GitLab Code Quality report are relative to it. */
    @get:Internal
    abstract val codeQualityBaseDirectory: Property<String>

    @get:OutputFile
    abstract val codeQualityReport: RegularFileProperty

    /** Receives the violations for the aggregated reports of the root project. */
    @get:Internal
    abstract val violationCollector: Property<PackageStructureViolationCollector>

    @TaskAction
    fun validateComponentDependencies() {
        val violations = findViolations()

        val sarifFile = sarifReport.get().asFile
        writePackageStructureReports(
            sarifFile = sarifFile,
            sarifBaseDirectory = reportBaseDirectory.get().asFile,
            codeQualityFile = codeQualityReport.get().asFile,
            codeQualityBaseDirectory = File(codeQualityBaseDirectory.get()),
            rules = listOf(HiddenComponentDependencyRule),
            violations = violations,
        )
        violationCollector.get().add(path, violations)
        logger.info("Component dependency reports of project '{}' written to '{}'.", projectPath, sarifFile.parentFile)

        if (violations.isNotEmpty()) {
            throw GradleException(
                violations.joinToString(
                    separator = "\n",
                    prefix = "There are dependencies on components that are not exposed:\n",
                    postfix = "\nSee report '$sarifFile'.",
                ) { "  ${it.message}" }
            )
        }
    }

    private fun findViolations(): List<HiddenComponentDependencyViolation> {
        val lookup = componentLookup.get()
        val source = lookup.projectsByPath[projectPath] ?: return emptyList()
        return declaredDependencies.get()
            .mapNotNull { dependency ->
                lookup.findViolation(source, dependency)?.also {
                    logger.info("Violation in configuration '{}': {}", dependency.configurationName, it)
                }
            }
            .distinct() // the same component can be declared in several configurations
            .map { HiddenComponentDependencyViolation(it, buildFile.get().asFile) }
    }

    private fun ComponentLookup.findViolation(source: ComponentProject, dependency: DeclaredProjectDependency): String? {
        val target = projectsByPath[dependency.targetProjectPath] ?: return null
        val targetComponent = when (componentLayout) {
            PROJECT -> target.components.single()
            SOURCE_SET -> target.components.firstOrNull { it.isProvidedBy(dependency.targetConfigurationName) }
        } ?: return null
        return exposureViolation(
            sourceModule = source.toModule(),
            sourceComponent = source.components.firstOrNull { it.name == dependency.sourceComponentName }?.toComponent(),
            targetModule = target.toModule(),
            targetComponent = targetComponent.toComponent(),
        )
    }

    private fun ComponentData.isProvidedBy(configurationName: String?) =
        configurationName == name.apiElementsConfigurationName() || configurationName == name.runtimeElementsConfigurationName()

    private fun ComponentProject.toModule(): FunctionalModule = DomainModule(
        reference = module.toReference(),
        components = components.map { it.toComponent() }.toSet(),
        usedLibraries = usedLibraries.map { it.toReference() }.toSet(),
    )

    private fun ModuleKey.toReference() = ModuleReference(parentProjectPath, name)

    private fun ComponentData.toComponent() = Component(
        reference = ComponentReference(name),
        plugin = null,
        dependsOn = emptySet(),
        withTestSourceSet = null,
        withTestFixturesSourceSet = null,
        exposed = exposed,
    )
}

/** Must be called after [registerValidatePackageStructureTask], which registers the aggregation of the reports. */
internal fun Project.registerValidateComponentDependenciesTask(
    projectConfigs: List<GradleProjectConfig>,
    settings: GlobalSettings,
) {
    if (project.path == project.rootProject.path) {
        project.registerValidateComponentDependenciesAggregateTask()
    } else {
        project.registerValidateComponentDependenciesExecutionTask(projectConfigs, settings.componentLayout)
    }
}

private fun Project.registerValidateComponentDependenciesAggregateTask() {
    val validationTaskPaths = subprojects.map { "${it.path}:$VALIDATE_COMPONENT_DEPENDENCIES_TASK" }
    tasks.register(VALIDATE_COMPONENT_DEPENDENCIES_TASK) {
        group = VERIFICATION_GROUP
        description = "Validates the component dependencies of all projects"

        dependsOn(validationTaskPaths)
    }
    tasks.named(AGGREGATE_REPORTS_TASK) { mustRunAfter(validationTaskPaths) }
}

private fun Project.registerValidateComponentDependenciesExecutionTask(
    projectConfigs: List<GradleProjectConfig>,
    componentLayout: ComponentLayout,
) {
    val projectPath = path
    val collector = packageStructureViolationCollector()
    tasks.register(VALIDATE_COMPONENT_DEPENDENCIES_TASK, ComponentDependencyValidationTask::class.java) {
        group = VERIFICATION_GROUP
        description = "Validates the component dependencies of project '$projectPath'."
        // the aggregated reports need the violations of every build, also if nothing changed
        outputs.upToDateWhen { false }
        // a finalizer runs even if the validation fails, so the aggregated reports are always written
        finalizedBy(":$AGGREGATE_REPORTS_TASK")
        violationCollector.set(collector)
        usesService(collector)

        val lookup = ComponentLookup(componentLayout, projectConfigs.componentProjectsByPath())
        componentLookup.set(lookup)
        // resolved lazily, so that dependencies declared after the configuration of this task are found as well
        declaredDependencies.set(
            project.provider { lookup.projectsByPath[projectPath]?.let { project.declaredProjectDependencies(componentLayout, it) }.orEmpty() }
        )
        buildFile.set(project.buildFile)
        reportBaseDirectory.set(sarifReportBaseDirectory())
        sarifReport.convention(layout.buildDirectory.file(SARIF_REPORT_PATH))
        codeQualityBaseDirectory.set(codeQualityReportBaseDirectory())
        codeQualityReport.convention(layout.buildDirectory.file(CODE_QUALITY_REPORT_PATH))
    }
}

private fun List<GradleProjectConfig>.componentProjectsByPath(): Map<String, ComponentProject> =
    mapNotNull { config ->
        when (config) {
            is GradleComponentProjectConfig -> config.path.value to config.module.toComponentProject(setOf(config.component))
            is GradleFunctionalModuleProjectConfig -> config.path.value to config.module.toComponentProject(config.module.components)
            is GradleBundleModuleProjectConfig -> null
        }
    }.toMap()

private fun FunctionalModule.toComponentProject(components: Set<Component>) = ComponentProject(
    module = reference.toKey(),
    usedLibraries = usedLibraries.map { it.toKey() },
    components = components.map { ComponentData(it.reference.name, it.exposed) },
)

private fun ModuleReference.toKey() = ModuleKey(parentProjectPath, name)

private fun Project.declaredProjectDependencies(
    componentLayout: ComponentLayout,
    componentProject: ComponentProject,
): List<DeclaredProjectDependency> = when (componentLayout) {
    PROJECT -> declaredProjectDependencies(PRODUCTION_CONFIGURATIONS, componentProject.components.single().name)
    SOURCE_SET -> declaredProjectDependencies(SHARED_PRODUCTION_CONFIGURATIONS, null) +
        componentProject.components.flatMap { declaredProjectDependencies(productionConfigurationsOf(it.name), it.name) }
}

/** The names come from the source set, because Gradle derives them from a normalized name ('web-api' → 'webApiImplementation'). */
private fun Project.productionConfigurationsOf(componentName: String): List<String> {
    val sourceSet = extensions.findByType(SourceSetContainer::class.java)?.findByName(componentName) ?: return emptyList()
    return listOf(
        sourceSet.apiConfigurationName,
        sourceSet.implementationConfigurationName,
        sourceSet.compileOnlyConfigurationName,
        sourceSet.compileOnlyApiConfigurationName,
        sourceSet.runtimeOnlyConfigurationName,
    )
}

private fun Project.declaredProjectDependencies(configurationNames: List<String>, sourceComponentName: String?) =
    configurationNames.mapNotNull { configurations.findByName(it) }.flatMap { configuration ->
        configuration.dependencies.filterIsInstance<ProjectDependency>().map {
            DeclaredProjectDependency(
                configurationName = configuration.name,
                sourceComponentName = sourceComponentName,
                targetProjectPath = it.path,
                targetConfigurationName = it.targetConfiguration,
            )
        }
    }

private val SHARED_PRODUCTION_CONFIGURATIONS = listOf(
    API_CONFIGURATION_NAME,
    IMPLEMENTATION_CONFIGURATION_NAME,
    COMPILE_ONLY_CONFIGURATION_NAME,
    RUNTIME_ONLY_CONFIGURATION_NAME,
)
private val PRODUCTION_CONFIGURATIONS = SHARED_PRODUCTION_CONFIGURATIONS + COMPILE_ONLY_API_CONFIGURATION_NAME

private const val VALIDATE_COMPONENT_DEPENDENCIES_TASK = "validateComponentDependencies"
private const val SARIF_REPORT_PATH = "reports/arciphant/validateComponentDependencies.sarif"
private const val CODE_QUALITY_REPORT_PATH = "reports/arciphant/component-dependencies-code-quality-report.json"
