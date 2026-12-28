package ch.ergon.arciphant.core

import ch.ergon.arciphant.dsl.ArciphantDsl
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import java.io.File

class ProjectDirsTest {

    private val rootDir = File("root").absoluteFile
    private val dsl = ArciphantDsl()

    @Test
    fun `it should accept modules with different project directories`() {
        with(dsl) {
            module(name = "orders", projectDir = "services/orders").createComponent("domain")
            module(name = "billing", projectDir = "services/billing").createComponent("domain")
            module(name = "stock").createComponent("domain")
        }

        assertDoesNotThrow { verifyProjectDirs() }
    }

    @Test
    fun `it should reject two modules with the same project directory`() {
        with(dsl) {
            module(name = "orders", projectDir = "services/x").createComponent("domain")
            module(name = "billing", projectDir = "services/x").createComponent("domain")
        }

        verifyRejected("Modules 'orders' and 'billing' have the same project directory 'services/x'.")
    }

    @Test
    fun `it should treat directories that differ only in separators as the same`() {
        with(dsl) {
            module(name = "orders", projectDir = "services/x").createComponent("domain")
            bundle(name = "app", projectDir = "services\\x/")
        }

        verifyRejected("Modules 'orders' and 'app' have the same project directory 'services/x'.")
    }

    @Test
    fun `it should treat a directory with a leading dot segment as the same`() {
        with(dsl) {
            module(name = "orders", projectDir = "services/x").createComponent("domain")
            module(name = "billing", projectDir = "./services/x").createComponent("domain")
        }

        verifyRejected("Modules 'orders' and 'billing' have the same project directory 'services/x'.")
    }

    @Test
    fun `it should treat an absolute and a relative directory as the same`() {
        with(dsl) {
            module(name = "orders", projectDir = "services/x").createComponent("domain")
            module(name = "billing", projectDir = rootDir.resolve("services/x").path).createComponent("domain")
        }

        verifyRejected("Modules 'orders' and 'billing' have the same project directory 'services/x'.")
    }

    @Test
    fun `it should reject the default directory of another module`() {
        with(dsl) {
            sourceSetComponentLayout()
            module(name = "orders").createComponent("domain")
            module(name = "billing", projectDir = "orders").createComponent("domain")
        }

        verifyRejected("Modules 'orders' and 'billing' have the same project directory 'orders'.")
    }

    @Test
    fun `it should reject the default directory of another module in the project layout`() {
        with(dsl) {
            module(name = "orders").createComponent("domain")
            module(name = "billing", projectDir = "orders").createComponent("web")
        }

        verifyRejected("Modules 'orders' and 'billing' have the same project directory 'orders'.")
    }

    @Test
    fun `it should reject the component directory of another module in the project layout`() {
        with(dsl) {
            module(name = "orders", projectDir = "services/orders").createComponent("domain")
            module(name = "billing", projectDir = "services/orders/domain").createComponent("domain")
        }

        verifyRejected("Projects ':orders:domain' and ':billing' have the same project directory 'services/orders/domain'.")
    }

    @Test
    fun `it should reject the directory of a base path`() {
        with(dsl) {
            module(name = "orders", basePath = "backend").createComponent("domain")
            bundle(name = "app", projectDir = "backend")
        }

        verifyRejected("Projects ':backend' and ':app' have the same project directory 'backend'.")
    }

    private fun verifyRejected(message: String) {
        assertThatThrownBy { verifyProjectDirs() }.hasMessage("Arciphant configuration error: $message")
    }

    private fun verifyProjectDirs() = ModuleRepository(dsl).load()
        .flatMap { it.toProjectConfigs(dsl.componentLayout) }
        .verifyDistinctProjectDirs(rootDir)
}
