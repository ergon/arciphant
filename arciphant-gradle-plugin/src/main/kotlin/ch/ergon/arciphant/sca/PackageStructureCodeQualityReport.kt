package ch.ergon.arciphant.sca

import groovy.json.JsonOutput
import java.io.File
import java.security.MessageDigest

/**
 * Writes the violations of the package structure validation as a GitLab Code Quality report (a subset of the Code
 * Climate format, see https://docs.gitlab.com/ci/testing/code_quality/#code-quality-report-format).
 *
 * File paths are relative to [baseDirectory], which must be the repository root for GitLab to link them.
 */
internal fun writePackageStructureCodeQualityReport(
    reportFile: File,
    baseDirectory: File,
    violations: List<PackageStructureViolation>,
) {
    val report = violations.map { violation ->
        val path = violation.file.relativePathTo(baseDirectory)
        mapOf(
            "type" to "issue",
            "check_name" to violation.rule.id,
            "description" to violation.rule.message(violation.file),
            "categories" to listOf("Style"),
            "severity" to "critical",
            // one violation per rule and file, so both identify it — without the line, which may move
            "fingerprint" to sha256("${violation.rule.id}:$path"),
            "location" to mapOf(
                "path" to path,
                "lines" to mapOf("begin" to violation.file.packageDeclarationLine()),
            ),
        )
    }
    reportFile.parentFile.mkdirs()
    reportFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(report)) + "\n")
}

/** The path relative to [baseDirectory] with '/' as separator, or the absolute path if the file is outside it. */
internal fun File.relativePathTo(baseDirectory: File): String {
    val path = absoluteFile.toPath().normalize()
    val basePath = baseDirectory.absoluteFile.toPath().normalize()
    if (!path.startsWith(basePath)) {
        return path.toString()
    }
    return basePath.relativize(path).joinToString("/")
}

/**
 * The line of the package declaration in JVM source files, otherwise 1. Consumers like GitLab Code Quality
 * require a line.
 */
internal fun File.packageDeclarationLine(): Int {
    if (extension !in SOURCE_FILE_EXTENSIONS) return 1
    return runCatching {
        useLines { lines -> lines.indexOfFirst { PACKAGE_DECLARATION.containsMatchIn(it) } + 1 }
    }.getOrDefault(0).coerceAtLeast(1)
}

private fun sha256(text: String) = MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray())
    .joinToString("") { "%02x".format(it) }

private val SOURCE_FILE_EXTENSIONS = setOf("java", "kt", "kts", "groovy", "scala")
private val PACKAGE_DECLARATION = Regex("""^\s*package\s""")
