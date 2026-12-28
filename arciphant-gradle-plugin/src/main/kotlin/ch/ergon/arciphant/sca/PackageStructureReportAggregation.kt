package ch.ergon.arciphant.sca

import ch.ergon.arciphant.util.SimpleTask
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Collects the violations of all 'validatePackageStructure' and 'validateComponentDependencies' tasks executed in the
 * current build, so the aggregated reports contain exactly the projects validated in this build (and no stale results
 * of earlier builds).
 */
internal abstract class PackageStructureViolationCollector : BuildService<BuildServiceParameters.None> {
    private val violationsByTaskPath = ConcurrentHashMap<String, List<ReportedViolation>>()

    fun add(taskPath: String, violations: List<ReportedViolation>) {
        violationsByTaskPath[taskPath] = violations
    }

    /** All collected violations, ordered by task path. */
    fun violations(): List<ReportedViolation> =
        violationsByTaskPath.toSortedMap().values.flatten()
}

/**
 * Writes the violations of all projects validated in the current build to aggregated reports in the root project.
 * It finalizes the 'validatePackageStructure' and 'validateComponentDependencies' tasks of every project, so it also
 * runs if a validation fails.
 */
@DisableCachingByDefault(because = "The task only aggregates the results of other tasks of the same build.")
internal abstract class PackageStructureReportAggregationTask : SimpleTask() {

    @get:Internal
    abstract val violationCollector: Property<PackageStructureViolationCollector>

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

    @TaskAction
    fun aggregateReports() {
        val violations = violationCollector.get().violations()
        writePackageStructureReports(
            sarifFile = sarifReport.get().asFile,
            sarifBaseDirectory = reportBaseDirectory.get().asFile,
            codeQualityFile = codeQualityReport.get().asFile,
            codeQualityBaseDirectory = File(codeQualityBaseDirectory.get()),
            rules = PackageStructureRule.entries + HiddenComponentDependencyRule,
            violations = violations,
        )
        logger.info(
            "Aggregated package structure reports ({} violations) written to '{}'.",
            violations.size,
            sarifReport.get().asFile.parentFile,
        )
    }
}

/** Writes the SARIF and the GitLab Code Quality report of the given violations. */
internal fun writePackageStructureReports(
    sarifFile: File,
    sarifBaseDirectory: File,
    codeQualityFile: File,
    codeQualityBaseDirectory: File,
    rules: List<ReportedRule>,
    violations: List<ReportedViolation>,
) {
    writePackageStructureSarifReport(sarifFile, sarifBaseDirectory, rules, violations)
    writePackageStructureCodeQualityReport(codeQualityFile, codeQualityBaseDirectory, violations)
}

internal fun Project.packageStructureViolationCollector(): Provider<PackageStructureViolationCollector> =
    gradle.sharedServices.registerIfAbsent(
        "arciphantPackageStructureViolations",
        PackageStructureViolationCollector::class.java,
    ) {}

/** The root project directory, as base of the file locations in the SARIF reports. */
internal fun Project.sarifReportBaseDirectory() = isolated.rootProject.projectDirectory

/**
 * The repository root as base of the file paths in the GitLab Code Quality reports: 'CI_PROJECT_DIR' in GitLab CI,
 * otherwise the root project directory.
 */
internal fun Project.codeQualityReportBaseDirectory(): Provider<String> =
    providers.environmentVariable("CI_PROJECT_DIR")
        .orElse(isolated.rootProject.projectDirectory.asFile.absolutePath)
