package ch.ergon.arciphant.sca

import java.io.File

/** A rule of a validation, as it appears in the SARIF report. */
internal interface ReportedRule {
    val id: String
    val shortDescription: String
}

/** A violation as the SARIF and the GitLab Code Quality report present it. */
internal interface ReportedViolation {
    val ruleId: String
    val message: String
    val file: File
    val line: Int

    /** Tells several violations of one rule in one file apart. Without absolute paths, since they differ per checkout. */
    val fingerprintDetail: String? get() = null
}
