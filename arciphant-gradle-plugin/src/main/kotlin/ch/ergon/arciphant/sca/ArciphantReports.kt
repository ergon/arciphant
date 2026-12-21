package ch.ergon.arciphant.dsl

import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider

/**
 * The aggregated package structure reports of the root project, available as extension 'reports' nested in the
 * 'arciphant' extension of the root project's build script.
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
    /** The aggregated SARIF report of the package structure validation. */
    val sarif: Provider<RegularFile>

    /** The aggregated GitLab Code Quality report of the package structure validation. */
    val codeQuality: Provider<RegularFile>
}

internal class DefaultArciphantReports(
    override val sarif: Provider<RegularFile>,
    override val codeQuality: Provider<RegularFile>,
) : ArciphantReports
