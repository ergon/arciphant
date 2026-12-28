package ch.ergon.arciphant.sca

import ch.ergon.arciphant.sca.PackageStructureRule.INVALID_PACKAGE
import ch.ergon.arciphant.sca.PackageStructureRule.NO_SOURCE_SET
import ch.ergon.arciphant.core.arciphantNestedExtensions
import ch.ergon.arciphant.dsl.ArciphantReports
import ch.ergon.arciphant.dsl.DefaultArciphantReports
import ch.ergon.arciphant.util.SimpleTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileTree
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.file.SourceDirectorySet
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.io.Serializable
import java.nio.file.Path
import javax.inject.Inject

/** A source directory whose files must live below the expected package. */
internal data class ValidatedSourceDirectory(
    val directoryPath: String,
    val expectedPackagePath: String,
    val resources: Boolean,
) : Serializable

/**
 * Validates that every source file lies in one of the project's source directories, below the expected
 * package of that directory. The source directories are the actual directories of the project's source
 * sets, so relocated directories (e.g. via 'arciphant.customizeAllComponents') are validated at their location.
 * Files under 'src/' that do not belong to any source set are reported as well.
 *
 * The violations are written to a SARIF report ([sarifReport]) and a GitLab Code Quality report
 * ([codeQualityReport]), also when the validation fails.
 */
@DisableCachingByDefault(because = "The task validates source files; its only outputs are reports.")
internal abstract class PackageStructureValidationTask @Inject constructor(
    private val objects: ObjectFactory,
) : SimpleTask() {
    /** The directories of the project's source sets and the expected package of each. */
    @get:Input
    abstract val validatedSourceDirectories: ListProperty<ValidatedSourceDirectory>

    /** Absolute roots configured via 'excludeSrcFolders'; their files are skipped. */
    @get:Input
    abstract val excludedSourceRoots: SetProperty<String>

    /** Whether files in resources directories are skipped ('excludeResourcesFolder'). */
    @get:Input
    abstract val excludeResourcesFolders: Property<Boolean>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val sourceFiles: ConfigurableFileTree = objects.fileTree()

    /** The root project directory; the file locations in the SARIF report are relative to it. */
    @get:Internal
    abstract val reportBaseDirectory: DirectoryProperty

    /** The SARIF report with all violations of the project. */
    @get:OutputFile
    abstract val sarifReport: RegularFileProperty

    /**
     * The repository root ('CI_PROJECT_DIR' in GitLab CI, otherwise the root project directory); the file paths in
     * the GitLab Code Quality report are relative to it.
     */
    @get:Internal
    abstract val codeQualityBaseDirectory: Property<String>

    /** The GitLab Code Quality report with all violations of the project. */
    @get:OutputFile
    abstract val codeQualityReport: RegularFileProperty

    /** Receives the violations for the aggregated reports of the root project. */
    @get:Internal
    abstract val violationCollector: Property<PackageStructureViolationCollector>

    @TaskAction
    fun validatePackageStructure() {
        logger.info("Validate package structure of project '$projectPath'.")
        val directories = validatedSourceDirectories.get()
            .map { SourceDirectory(File(it.directoryPath).toPath(), it.expectedPackageSegments(), it.resources) }
            .sortedByDescending { it.path.nameCount } // the innermost directory owns a file of nested directories
        directories.forEach {
            logger.info("Expected package '{}' in source directory '{}'.", it.packageSegments.joinToString("/"), it.path)
        }
        val excludedRoots = excludedSourceRoots.get().map { File(it).toPath() }

        val invalidPackageViolations = mutableListOf<PackageStructureViolation>()
        val unassignedFiles = mutableListOf<File>()
        collectSourceFiles(directories).forEach { file ->
            val path = file.toPath()
            if (excludedRoots.any { path.startsWith(it) }) return@forEach
            val directory = directories.firstOrNull { path.startsWith(it.path) }
            when {
                directory == null -> unassignedFiles.add(file)
                directory.resources && excludeResourcesFolders.get() -> {}
                !directory.containsInExpectedPackage(path) -> invalidPackageViolations.add(
                    PackageStructureViolation(file, INVALID_PACKAGE, directory.packageSegments.joinToString("."))
                )
            }
        }

        val violations = invalidPackageViolations.sortedBy { it.file.path } +
            unassignedFiles.sortedBy { it.path }.map { PackageStructureViolation(it, NO_SOURCE_SET) }
        violations.forEach { logger.error(it.message) }

        val sarifFile = sarifReport.get().asFile
        writePackageStructureReports(
            sarifFile = sarifFile,
            sarifBaseDirectory = reportBaseDirectory.get().asFile,
            codeQualityFile = codeQualityReport.get().asFile,
            codeQualityBaseDirectory = File(codeQualityBaseDirectory.get()),
            rules = PackageStructureRule.entries,
            violations = violations,
        )
        violationCollector.get().add(path, violations)
        logger.info("Package structure reports of project '{}' written to '{}'.", projectPath, sarifFile.parentFile)

        if (violations.isNotEmpty()) {
            throw GradleException(
                "There are source files with invalid package names. See error log above or report '$sarifFile'."
            )
        }
        logger.info("Package structure of project '$projectPath' is valid.")
    }

    /** All files under 'src/' plus the files of source directories located elsewhere. */
    private fun collectSourceFiles(directories: List<SourceDirectory>): Set<File> {
        val files = mutableSetOf<File>()
        files += sourceFiles.files
        directories.forEach { directory ->
            val tree = objects.fileTree()
            tree.setDir(directory.path.toFile())
            files += tree.files
        }
        return files
    }

    private data class SourceDirectory(
        val path: Path,
        val packageSegments: List<String>,
        val resources: Boolean,
    ) {
        /** True when the file lies below this directory's expected package. */
        fun containsInExpectedPackage(file: Path): Boolean {
            val relative = path.relativize(file)
            return relative.nameCount > packageSegments.size &&
                packageSegments.withIndex().all { (index, segment) -> relative.getName(index).toString() == segment }
        }
    }

    private fun ValidatedSourceDirectory.expectedPackageSegments() =
        expectedPackagePath.split("/").filter { it.isNotEmpty() }
}

internal fun Project.registerValidatePackageStructureTask(
    settings: PackageStructureValidationSettings,
    validatedProject: ValidatedProject?,
) {
    if (project.path == project.rootProject.path) {
        project.registerValidatePackageStructureAggregateTask()
    } else {
        project.registerValidatePackageStructureExecutionTask(settings, validatedProject)
    }
}

private fun Project.registerValidatePackageStructureAggregateTask() {
    val validationTaskPaths = subprojects.map { "${it.path}:$VALIDATE_PACKAGE_STRUCTURE_TASK" }
    tasks.register(VALIDATE_PACKAGE_STRUCTURE_TASK) {
        group = GROUP
        description = "Validates the package structure of all projects"

        dependsOn(validationTaskPaths)
    }

    val collector = packageStructureViolationCollector()
    val aggregationTask = tasks.register(AGGREGATE_REPORTS_TASK, PackageStructureReportAggregationTask::class.java) {
        group = GROUP
        description = "Aggregates the package structure and component dependency reports of all projects validated in this build."
        // the validations finalize this task; it waits for all of them in the task graph
        mustRunAfter(validationTaskPaths)
        outputs.upToDateWhen { false }

        violationCollector.set(collector)
        usesService(collector)
        reportBaseDirectory.set(sarifReportBaseDirectory())
        sarifReport.convention(layout.buildDirectory.file(SARIF_REPORT_PATH))
        codeQualityBaseDirectory.set(codeQualityReportBaseDirectory())
        codeQualityReport.convention(layout.buildDirectory.file(CODE_QUALITY_REPORT_PATH))
    }

    // the providers carry the aggregation task, so consumers get the task ordering from their inputs
    arciphantNestedExtensions().add(
        ArciphantReports::class.java,
        REPORTS_EXTENSION,
        DefaultArciphantReports(
            sarif = aggregationTask.flatMap { it.sarifReport },
            codeQuality = aggregationTask.flatMap { it.codeQualityReport },
        ),
    )
}

private fun Project.registerValidatePackageStructureExecutionTask(
    settings: PackageStructureValidationSettings,
    validatedProject: ValidatedProject?,
) {
    val projectPath = path
    val collector = packageStructureViolationCollector()
    tasks.register(VALIDATE_PACKAGE_STRUCTURE_TASK, PackageStructureValidationTask::class.java) {
        group = GROUP
        description = "Validates the package structure of project '$projectPath'."
        enabled = projectPath !in settings.excludedProjectPaths
        // not all validated files are task inputs (source directories outside 'src/'), so always validate
        outputs.upToDateWhen { false }
        // a finalizer runs even if the validation fails, so the aggregated reports are always written
        finalizedBy(":$AGGREGATE_REPORTS_TASK")
        violationCollector.set(collector)
        usesService(collector)

        // resolved lazily: the task is configured after the project is evaluated, so customized source
        // directories and source sets added by plugins are final at that point
        validatedSourceDirectories.set(
            project.provider { resolveValidatedSourceDirectories(project, settings, validatedProject, projectPath) }
        )
        excludedSourceRoots.set(
            settings.excludedSrcFolders.map { projectDir.resolve("src/$it").absolutePath }.toSet()
        )
        excludeResourcesFolders.set(settings.excludeResourcesFolder)
        sourceFiles.from(projectDir)
        sourceFiles.include("src/**")
        reportBaseDirectory.set(sarifReportBaseDirectory())
        sarifReport.convention(layout.buildDirectory.file(SARIF_REPORT_PATH))
        codeQualityBaseDirectory.set(codeQualityReportBaseDirectory())
        codeQualityReport.convention(layout.buildDirectory.file(CODE_QUALITY_REPORT_PATH))
    }
}

private fun resolveValidatedSourceDirectories(
    project: Project,
    settings: PackageStructureValidationSettings,
    validatedProject: ValidatedProject?,
    projectPath: String,
): List<ValidatedSourceDirectory> {
    val sourceSets = project.extensions.findByName("sourceSets") as? SourceSetContainer ?: return emptyList()
    val componentBySourceSetName = validatedProject?.componentSourceSets.orEmpty()
        .flatMap { component -> component.sourceSetNames.map { it to component.componentName } }
        .toMap()
    val buildDir = project.layout.buildDirectory.get().asFile.toPath()

    return sourceSets.flatMap { sourceSet ->
        val expectedPackage =
            settings.determinePackageFor(projectPath, validatedProject, componentBySourceSetName[sourceSet.name])
        val resourceDirs = sourceSet.resources.srcDirs
        sourceSet.sourceDirectories()
            .filterNot { it.toPath().startsWith(buildDir) } // generated sources are not validated
            .map { ValidatedSourceDirectory(it.absolutePath, expectedPackage, resources = it in resourceDirs) }
    }.distinctBy { it.directoryPath }
}

/** All source directories of the source set: java and resources, plus the Kotlin directories if present. */
private fun SourceSet.sourceDirectories(): Set<File> {
    val kotlinDirs = ((this as? ExtensionAware)?.extensions?.findByName("kotlin") as? SourceDirectorySet)
        ?.srcDirs ?: emptySet()
    return allSource.srcDirs + kotlinDirs
}

private const val VALIDATE_PACKAGE_STRUCTURE_TASK = "validatePackageStructure"
private const val GROUP = "verification"
private const val SARIF_REPORT_PATH = "reports/arciphant/validatePackageStructure.sarif"
private const val CODE_QUALITY_REPORT_PATH = "reports/arciphant/gl-code-quality-report.json"
internal const val AGGREGATE_REPORTS_TASK = "aggregatePackageStructureReports"
private const val REPORTS_EXTENSION = "reports"
