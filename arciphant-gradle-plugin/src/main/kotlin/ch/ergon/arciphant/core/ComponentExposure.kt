package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.model.Component
import ch.ergon.arciphant.core.model.FunctionalModule

/** Null when the dependency is allowed, otherwise the message of the violation (without a prefix). */
internal fun exposureViolation(
    sourceModule: FunctionalModule,
    sourceComponent: Component?, // null: a configuration that all components of the module share
    targetModule: FunctionalModule,
    targetComponent: Component,
): String? {
    val isSameModule = sourceModule.reference == targetModule.reference
    val isSameComponentOfUsedLibrary = targetModule.reference in sourceModule.usedLibraries &&
            sourceComponent?.reference == targetComponent.reference
    if (isSameModule || targetComponent.exposed || isSameComponentOfUsedLibrary) return null

    val source = listOfNotNull(
        sourceComponent?.let { "component '${it.reference.name}' of" },
        "module '${sourceModule.reference.name}'",
    ).joinToString(" ")
    return "$source must not depend on component '${targetComponent.reference.name}' of module '${targetModule.reference.name}', because that component is not exposed."
}
