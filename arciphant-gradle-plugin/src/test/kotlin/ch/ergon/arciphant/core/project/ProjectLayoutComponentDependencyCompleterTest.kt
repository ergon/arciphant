package ch.ergon.arciphant.core.project

import ch.ergon.arciphant.core.ComponentDependencyExtension
import ch.ergon.arciphant.core.ComponentDependencyRegistry
import ch.ergon.arciphant.core.model.ComponentReference
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.Module
import ch.ergon.arciphant.core.model.ModuleReference
import ch.ergon.arciphant.core.model.component
import ch.ergon.arciphant.util.configuration
import ch.ergon.arciphant.util.javaProject
import ch.ergon.arciphant.util.projectDependencyPaths
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test

class ProjectLayoutComponentDependencyCompleterTest {

    private val root = ProjectBuilder.builder().withName("root").build()
    private val project = javaProject(name = "domain", parent = root)
    private val registry = ComponentDependencyRegistry()

    init {
        val exam = subProject(name = "exam", parent = root)
        subProject(name = "api", parent = exam)
        ProjectLayoutComponentDependencyCompleter(project, registry).register()
    }

    @Test
    fun `it should add an api dependency on a component project of another module`() {
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("api", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("api").projectDependencyPaths()).containsExactly(":exam:api")
        assertThat(project.configuration("implementation").projectDependencyPaths()).isEmpty()
    }

    @Test
    fun `it should add an implementation dependency on a component project of another module`() {
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("implementation", arciphantComponent(module = "exam", component = "api"))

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
        val arciphantComponent = componentDependencyExtension(modules = listOf(module))

        project.dependencies.add("api", arciphantComponent(module = "course", component = "api"))

        assertThat(project.configuration("api").projectDependencyPaths()).containsExactly(":modules:course:api")
    }

    @Test
    fun `it should mirror an api dependency to the api scope of the test fixtures`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("api", arciphantComponent(module = "exam", component = "api"))

        // besides the self-dependency added by the java-test-fixtures plugin itself
        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).contains(":exam:api")
        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .doesNotContain(":exam:api")
    }

    @Test
    fun `it should mirror an implementation dependency to the implementation scope of the test fixtures`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("implementation", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .contains(":exam:api")
        assertThat(project.configuration("testImplementation").projectDependencyPaths()).contains(":exam:api")
        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).doesNotContain(":exam:api")
    }

    @Test
    fun `it should defer the test fixtures dependency until the java-test-fixtures plugin is applied`() {
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("api", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configurations.findByName("testFixturesApi")).isNull()

        project.pluginManager.apply("java-test-fixtures")

        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).contains(":exam:api")
    }

    @Test
    fun `it should add the target test fixtures to a test fixtures implementation dependency`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("testFixturesImplementation", arciphantComponent(module = "exam", component = "api"))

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
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("testFixturesApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("testFixturesApi").projectDependencyPaths().filter { it == ":exam:api" })
            .hasSize(2)
        assertThat(project.configuration("testImplementation").projectDependencyPaths()).doesNotContain(":exam:api")
    }

    @Test
    fun `it should add the target test fixtures to a test implementation dependency`() {
        project.pluginManager.apply("java-test-fixtures")
        val arciphantComponent = componentDependencyExtension()

        project.dependencies.add("testImplementation", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("testImplementation").projectDependencyPaths().filter { it == ":exam:api" })
            .hasSize(2)
        assertThat(project.configuration("testFixturesImplementation").projectDependencyPaths())
            .doesNotContain(":exam:api")
    }

    @Test
    fun `it should not complete hand-written project dependencies`() {
        project.pluginManager.apply("java-test-fixtures")
        componentDependencyExtension()

        project.dependencies.add("api", project.dependencies.project(":exam:api"))

        assertThat(project.configuration("api").projectDependencyPaths()).containsExactly(":exam:api")
        assertThat(project.configuration("testFixturesApi").projectDependencyPaths()).doesNotContain(":exam:api")
    }

    @Test
    fun `it should reject an unknown target module`() {
        assertThatThrownBy { componentDependencyExtension()(module = "billing", component = "api") }
            .hasMessage("Arciphant configuration error: Module with name 'billing' does not exist.")
    }

    @Test
    fun `it should reject an unknown component of the target module`() {
        assertThatThrownBy { componentDependencyExtension()(module = "exam", component = "db") }
            .hasMessage("Arciphant configuration error: Component with name 'db' does not exist in module 'exam'.")
    }

    private fun componentDependencyExtension(modules: List<Module> = examModules()) =
        ComponentDependencyExtension(modules, registry, project.projectLayoutComponentDependency())

    private fun examModules(): List<Module> = listOf(
        DomainModule(
            reference = ModuleReference(name = "exam"),
            components = setOf(component(ComponentReference("api"))),
        )
    )

    private fun subProject(name: String, parent: Project): Project =
        ProjectBuilder.builder().withName(name).withParent(parent).build()

}
