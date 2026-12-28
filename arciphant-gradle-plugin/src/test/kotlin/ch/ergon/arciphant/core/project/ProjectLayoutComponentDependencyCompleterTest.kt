package ch.ergon.arciphant.core.project

import ch.ergon.arciphant.core.ArciphantProjectExtension
import ch.ergon.arciphant.core.ComponentDependencyRegistry
import ch.ergon.arciphant.core.model.ComponentReference
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.Module
import ch.ergon.arciphant.core.model.ModuleReference
import ch.ergon.arciphant.core.model.component
import ch.ergon.arciphant.util.configuration
import ch.ergon.arciphant.util.dynamicTest
import ch.ergon.arciphant.util.javaProject
import ch.ergon.arciphant.util.projectDependencyPaths
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

class ProjectLayoutComponentDependencyCompleterTest {

    private val root = ProjectBuilder.builder().withName("root").build()
    private val project = javaProject(name = "domain", parent = root)
    private val registry = ComponentDependencyRegistry()

    init {
        val exam = subProject(name = "exam", parent = root)
        subProject(name = "api", parent = exam)
        ProjectLayoutComponentDependencyCompleter(project, registry, sourceModule = null, sourceComponent = null)
            .register()
    }

    @Nested
    inner class ExposedTest {

        private val bl = javaProject(name = "bl", parent = subProject(name = "payment", parent = root))
        private val blComponent = component(ComponentReference("bl"))
        private val paymentModule = DomainModule(
            reference = ModuleReference(name = "payment"),
            components = setOf(blComponent),
        )
        private val ledgerModule = DomainModule(
            reference = ModuleReference(name = "ledger"),
            components = setOf(component(ComponentReference("persistence")).copy(exposed = false)),
        )
        private val arciphant = ArciphantProjectExtension(
            listOf(paymentModule, ledgerModule),
            registry,
            bl.projectLayoutComponentDependency(),
        )

        init {
            subProject(name = "persistence", parent = subProject(name = "ledger", parent = root))
        }

        @Test
        fun `it should reject a production dependency on a hidden component`() {
            registerPaymentBlCompleter()

            assertThatThrownBy { bl.dependencies.add("implementation", hiddenComponent()) }
                .hasMessage(
                    "Arciphant configuration error: component 'bl' of module 'payment' must not depend on component 'persistence' of module 'ledger', because that component is not exposed."
                )
        }

        @Test
        fun `it should accept a test dependency on a hidden component`() {
            bl.pluginManager.apply("java-test-fixtures")
            registerPaymentBlCompleter()

            bl.dependencies.add("testImplementation", hiddenComponent())

            assertThat(bl.configuration("testImplementation").projectDependencyPaths().filter { it == ":ledger:persistence" })
                .hasSize(2)
        }

        @Test
        fun `it should accept a dependency of a project without components on a hidden component`() {
            ProjectLayoutComponentDependencyCompleter(bl, registry, sourceModule = null, sourceComponent = null)
                .register()

            bl.dependencies.add("implementation", hiddenComponent())

            assertThat(bl.configuration("implementation").projectDependencyPaths())
                .containsExactly(":ledger:persistence")
        }

        private fun hiddenComponent() = arciphant.component(module = "ledger", component = "persistence")

        private fun registerPaymentBlCompleter() {
            ProjectLayoutComponentDependencyCompleter(bl, registry, paymentModule, blComponent).register()
        }
    }

    @Test
    fun `it should add an api dependency on a component project of another module`() {
        val arciphant = createArciphantExtension()

        project.dependencies.add("api", arciphant.component(module = "exam", component = "api"))

        assertThat(project.configuration("api").projectDependencyPaths()).containsExactly(":exam:api")
        assertThat(project.configuration("implementation").projectDependencyPaths()).isEmpty()
    }

    @Test
    fun `it should add an implementation dependency on a component project of another module`() {
        val arciphant = createArciphantExtension()

        project.dependencies.add("implementation", arciphant.component(module = "exam", component = "api"))

        assertThat(project.configuration("implementation").projectDependencyPaths()).containsExactly(":exam:api")
        assertThat(project.configuration("api").projectDependencyPaths()).isEmpty()
    }

    @Test
    fun `it should resolve the target project path from the module reference path`() {
        val modulesFolder = subProject(name = "modules", parent = root)
        val course = subProject(name = "course", parent = modulesFolder)
        subProject(name = "api", parent = course)
        val module = DomainModule(
            reference = ModuleReference(parentProjectPath = listOf("modules"), name = "course"),
            components = setOf(component(ComponentReference("api"))),
        )
        val arciphant = createArciphantExtension(modules = listOf(module))

        project.dependencies.add("api", arciphant.component(module = "course", component = "api"))

        assertThat(project.configuration("api").projectDependencyPaths()).containsExactly(":modules:course:api")
    }

    @Test
    fun `it should mirror an api dependency to the api scope of the test fixtures`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphant = createArciphantExtension()

        project.dependencies.add("api", arciphant.component(module = "exam", component = "api"))

        // besides the self-dependency added by the java-test-fixtures plugin itself
        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).contains(":exam:api")
        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .doesNotContain(":exam:api")
    }

    @Test
    fun `it should mirror an implementation dependency to the implementation scope of the test fixtures`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphant = createArciphantExtension()

        project.dependencies.add("implementation", arciphant.component(module = "exam", component = "api"))

        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .contains(":exam:api")
        assertThat(project.configuration("testImplementation").projectDependencyPaths()).contains(":exam:api")
        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).doesNotContain(":exam:api")
    }

    @Test
    fun `it should defer the test fixtures dependency until the java-test-fixtures plugin is applied`() {
        val arciphant = createArciphantExtension()

        project.dependencies.add("api", arciphant.component(module = "exam", component = "api"))

        assertThat(project.configurations.findByName("testFixturesApi")).isNull()

        project.pluginManager.apply("java-test-fixtures")

        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).contains(":exam:api")
    }

    @Test
    fun `it should add the target test fixtures to a test fixtures implementation dependency`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphant = createArciphantExtension()

        project.dependencies.add("testFixturesImplementation", arciphant.component(module = "exam", component = "api"))

        // the dependency itself and the one on the test fixtures of the target
        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .containsExactly(":exam:api", ":exam:api")
        assertThat(project.configuration("testImplementation").projectDependencyPaths()).contains(":exam:api")
        assertThat(project.configuration("implementation").projectDependencyPaths()).isEmpty()
        assertThat(project.configuration("api").projectDependencyPaths()).isEmpty()
    }

    @Test
    fun `it should add the target test fixtures to a test fixtures api dependency`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphant = createArciphantExtension()

        project.dependencies.add("testFixturesApi", arciphant.component(module = "exam", component = "api"))

        assertThat(project.configuration("testFixturesApi").projectDependencyPaths().filter { it == ":exam:api" })
            .hasSize(2)
        assertThat(project.configuration("testImplementation").projectDependencyPaths()).doesNotContain(":exam:api")
    }

    @Test
    fun `it should add the target test fixtures to a test implementation dependency`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphant = createArciphantExtension()

        project.dependencies.add("testImplementation", arciphant.component(module = "exam", component = "api"))

        assertThat(project.configuration("testImplementation").projectDependencyPaths().filter { it == ":exam:api" })
            .hasSize(2)
        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .doesNotContain(":exam:api")
    }

    @Test
    fun `it should not complete hand-written project dependencies`() {
        project.pluginManager.apply("java-test-fixtures")
        createArciphantExtension()

        project.dependencies.add("api", project.dependencies.project(":exam:api"))

        assertThat(project.configuration("api").projectDependencyPaths()).containsExactly(":exam:api")
        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).doesNotContain(":exam:api")
    }

    @TestFactory
    fun `it should resolve the short form with a module and component path`() = dynamicTest(
        "exam:api" to ":exam:api",
        ":exam:api" to ":exam:api",
    ) { createArciphantExtension().component(it).path }

    @TestFactory
    fun `it should reject an invalid module and component path`() =
        listOf("exam", "exam:api:extra", "::exam:api", "exam:", ":api", "", ":").map { path ->
            DynamicTest.dynamicTest("'$path'") {
                assertThatThrownBy { createArciphantExtension().component(path) }
                    .isInstanceOf(IllegalArgumentException::class.java)
                    .hasMessage(
                        "Arciphant error: invalid component path '$path'. Expected '<module>:<component>', e.g. 'course:api'."
                    )
            }
        }

    @Test
    fun `it should reject an unknown target module`() {
        assertThatThrownBy { createArciphantExtension().component(module = "billing", component = "api") }
            .hasMessage("Arciphant configuration error: Module with name 'billing' does not exist.")
    }

    @Test
    fun `it should reject an unknown component of the target module`() {
        assertThatThrownBy { createArciphantExtension().component(module = "exam", component = "db") }
            .hasMessage("Arciphant configuration error: Component with name 'db' does not exist in module 'exam'.")
    }

    private fun createArciphantExtension(modules: List<Module> = examModules()) =
        ArciphantProjectExtension(modules, registry, project.projectLayoutComponentDependency())

    private fun examModules(): List<Module> = listOf(
        DomainModule(
            reference = ModuleReference(name = "exam"),
            components = setOf(component(ComponentReference("api"))),
        )
    )

    private fun subProject(name: String, parent: Project): Project =
        ProjectBuilder.builder().withName(name).withParent(parent).build()

}
