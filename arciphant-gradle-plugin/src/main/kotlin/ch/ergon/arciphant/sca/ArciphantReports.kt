package ch.ergon.arciphant.dsl

import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider

/**
 * The aggregated reports of the package structure and component dependency validation, available as extension
 * 'reports' nested in the 'arciphant' extension of the root project's build script.
 *
 * The providers carry the task that writes the report: a task that declares one of them as input runs after the
 * report is written, without referring to the task by name, e.g.:
 *
 * ```
 * tasks.register("codeQuality") {
 *     val report = arciphant.reports.codeQuality
 *     inputs.files(report)
 *     doLast { println(report.get().asFile.readText()) }
 * }
 * ```
 */
interface ArciphantReports {
    /** The aggregated SARIF report of both validations. */
    val sarif: Provider<RegularFile>

    /** The aggregated GitLab Code Quality report of both validations. */
    val codeQuality: Provider<RegularFile>
}

internal class DefaultArciphantReports(
    override val sarif: Provider<RegularFile>,
    override val codeQuality: Provider<RegularFile>,
) : ArciphantReports
