package ch.ergon.arciphant.sca

import groovy.json.JsonOutput
import java.io.File
import java.net.URI

/** A rule of the package structure validation, as it appears in the SARIF report. */
internal enum class PackageStructureRule(
    override val id: String,
    override val shortDescription: String,
    private val messageSuffix: String,
) : ReportedRule {
    INVALID_PACKAGE(
        id = "InvalidPackageName",
        shortDescription = "The source file does not lie below the expected package of its source directory.",
        messageSuffix = "has invalid package name.",
    ),
    NO_SOURCE_SET(
        id = "SourceFileOutsideSourceSet",
        shortDescription = "The source file does not belong to any source set of the project.",
        messageSuffix = "does not belong to any source set.",
    ),
    ;

    fun message(file: File) = "Source file '${file.path}' $messageSuffix"
}

/** A violating source file; [expectedPackage] (e.g. 'com.example.orders') is known for invalid packages only. */
internal data class PackageStructureViolation(
    override val file: File,
    val rule: PackageStructureRule,
    val expectedPackage: String? = null,
) : ReportedViolation {
    override val ruleId: String get() = rule.id
    override val message: String
        get() = rule.message(file) +
            (expectedPackage?.let { " Expected package '$it' or a subpackage of it." } ?: "")
    override val line: Int get() = file.packageDeclarationLine()
}

/**
 * Writes the violations as a SARIF 2.1.0 report
 * (https://docs.oasis-open.org/sarif/sarif/v2.1.0/sarif-v2.1.0.html).
 *
 * File locations are URIs relative to [baseDirectory] (the root project directory) without a 'uriBaseId', so
 * consumers resolve them against the directory they analyze (e.g. the repository root for GitHub Code Scanning,
 * the working directory for the 'violations' library used to create GitLab Code Quality reports).
 *
 * [rules] are all rules that the validation checks, also those without a violation.
 */
internal fun writePackageStructureSarifReport(
    reportFile: File,
    baseDirectory: File,
    rules: List<ReportedRule>,
    violations: List<ReportedViolation>,
) {
    val report = mapOf(
        "\$schema" to "https://json.schemastore.org/sarif-2.1.0.json",
        "version" to "2.1.0",
        "runs" to listOf(
            mapOf(
                "tool" to mapOf(
                    "driver" to mapOf(
                        "name" to "Arciphant",
                        "informationUri" to DOCUMENTATION_URI,
                        "rules" to rules.map { rule ->
                            mapOf(
                                "id" to rule.id,
                                "shortDescription" to mapOf("text" to rule.shortDescription),
                                "helpUri" to DOCUMENTATION_URI,
                                "defaultConfiguration" to mapOf("level" to "error"),
                            )
                        },
                    ),
                ),
                "results" to violations.map { violation ->
                    mapOf(
                        "ruleId" to violation.ruleId,
                        "ruleIndex" to rules.indexOfFirst { it.id == violation.ruleId },
                        "level" to "error",
                        "message" to mapOf("text" to violation.message),
                        "locations" to listOf(
                            mapOf(
                                "physicalLocation" to mapOf(
                                    "artifactLocation" to mapOf("uri" to violation.file.toSarifUri(baseDirectory)),
                                    "region" to mapOf("startLine" to violation.line),
                                ),
                            ),
                        ),
                    )
                },
            ),
        ),
    )
    reportFile.parentFile.mkdirs()
    reportFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(report)) + "\n")
}

/** A URI relative to [baseDirectory] if the file lies below it, otherwise an absolute 'file' URI. */
private fun File.toSarifUri(baseDirectory: File): String {
    val relativePath = relativePathTo(baseDirectory)
    if (File(relativePath).isAbsolute) {
        return absoluteFile.toPath().normalize().toUri().toASCIIString()
    }
    return URI(null, null, relativePath, null).toASCIIString()
}

private const val DOCUMENTATION_URI = "https://ergon.github.io/arciphant/validate-project-structure"
