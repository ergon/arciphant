package ch.ergon.arciphant.core

import ch.ergon.arciphant.core.model.ComponentReference
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.FunctionalModule
import ch.ergon.arciphant.core.model.LibraryModule
import ch.ergon.arciphant.core.model.ModuleReference
import ch.ergon.arciphant.core.model.component
import ch.ergon.arciphant.core.model.getComponent
import ch.ergon.arciphant.util.dynamicTest
import org.junit.jupiter.api.TestFactory

class ComponentExposureTest {

    private val components = setOf(
        component(ComponentReference("api"), exposed = true),
        component(ComponentReference("bl"), exposed = false),
        component(ComponentReference("persistence"), exposed = false),
    )

    private val base = LibraryModule(ModuleReference(name = "base"), components)
    private val ledger = DomainModule(ModuleReference(name = "ledger"), components)
    private val payment = DomainModule(ModuleReference(name = "payment"), components)
    private val paymentUsingBase = payment.copy(usedLibraries = setOf(base.reference))

    @TestFactory
    fun testExposureViolation() = dynamicTest(
        TestCase(payment, "bl", ledger, "api") to null,
        TestCase(payment, "bl", ledger, "persistence") to
                "component 'bl' of module 'payment' must not depend on component 'persistence' of module 'ledger', because that component is not exposed.",
        TestCase(payment, "bl", payment, "persistence") to null,
        TestCase(paymentUsingBase, "bl", base, "bl") to null,
        TestCase(paymentUsingBase, "bl", base, "persistence") to
                "component 'bl' of module 'payment' must not depend on component 'persistence' of module 'base', because that component is not exposed.",
        TestCase(payment, "bl", base, "bl") to
                "component 'bl' of module 'payment' must not depend on component 'bl' of module 'base', because that component is not exposed.",
        TestCase(payment, null, ledger, "persistence") to
                "module 'payment' must not depend on component 'persistence' of module 'ledger', because that component is not exposed.",
        displayNameFn = { input, output -> "${input.displayName} -> $output" },
    ) {
        exposureViolation(
            sourceModule = it.sourceModule,
            sourceComponent = it.sourceComponentName?.let(it.sourceModule::getComponent),
            targetModule = it.targetModule,
            targetComponent = it.targetModule.getComponent(it.targetComponentName),
        )
    }

    private data class TestCase(
        val sourceModule: FunctionalModule,
        val sourceComponentName: String?,
        val targetModule: FunctionalModule,
        val targetComponentName: String,
    ) {
        val displayName: String
            get() {
                val usedLibraryNames = sourceModule.usedLibraries.map { it.name }
                return "${sourceModule.reference.name}:$sourceComponentName (uses $usedLibraryNames) on ${targetModule.reference.name}:$targetComponentName"
            }
    }

}
