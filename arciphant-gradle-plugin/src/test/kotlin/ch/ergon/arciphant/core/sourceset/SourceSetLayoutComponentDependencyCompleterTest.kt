package ch.ergon.arciphant.core.sourceset

import ch.ergon.arciphant.core.ComponentDependencyExtension
import ch.ergon.arciphant.core.ComponentDependencyRegistry
import ch.ergon.arciphant.core.SourceSetComponentSettings
import ch.ergon.arciphant.core.model.ComponentReference
import ch.ergon.arciphant.core.model.Module
import ch.ergon.arciphant.core.model.Component
import ch.ergon.arciphant.core.model.component
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.ModuleReference
import ch.ergon.arciphant.core.sourceSetComponentSettings
import ch.ergon.arciphant.util.configuration
import ch.ergon.arciphant.util.javaProject
import ch.ergon.arciphant.util.projectDependencyConfigurations
import ch.ergon.arciphant.util.projectDependencyPaths
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.kotlin.dsl.project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test

class SourceSetLayoutComponentDependencyCompleterTest {

    private val root = ProjectBuilder.builder().withName("root").build()
    private val project = javaProject(name = "certificate", parent = root)
    private val defaultSettings = sourceSetComponentSettings()
    private val registry = ComponentDependencyRegistry()

    init {
        javaProject(name = "exam", parent = root)
    }

    @Test
    fun `it should create a project dependency on the api elements of the target component`() {
        val arciphantComponent = componentDependencyExtension()

        val notation = arciphantComponent(module = "exam", component = "api")

        assertThat(notation.path).isEqualTo(":exam")
        assertThat(notation.targetConfiguration).isEqualTo("apiApiElements")
    }

    @Test
    fun `it should add an api dependency on a component of another module`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainApi").projectDependencyPaths()).containsExactly(":exam")
        assertThat(project.configuration("domainApi").projectDependencyConfigurations())
            .containsExactly("apiApiElements")
        assertThat(project.configuration("domainRuntimeOnly").projectDependencyConfigurations())
            .containsExactly("apiRuntimeElements")
    }

    @Test
    fun `it should add an implementation dependency on a component of another module`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainImplementation", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainImplementation").projectDependencyConfigurations())
            .containsExactly("apiApiElements")
        assertThat(project.configuration("domainApi").projectDependencyConfigurations()).isEmpty()
    }

    @Test
    fun `it should link test fixtures when both source and target component have a test fixtures source set`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainTestFixturesApi").projectDependencyPaths())
            .containsExactly(":exam")
        assertThat(project.configuration("domainTestFixturesApi").projectDependencyConfigurations())
            .containsExactly("apiTestFixturesApiElements")
        assertThat(project.configuration("domainTestFixturesRuntimeOnly").projectDependencyConfigurations())
            .containsExactly("apiTestFixturesRuntimeElements")
    }

    @Test
    fun `it should add a test fixtures implementation dependency without touching the production source set`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainTestFixturesImplementation", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainTestFixturesImplementation").projectDependencyConfigurations())
            .containsExactly("apiApiElements", "apiTestFixturesApiElements")
        assertThat(project.configuration("domainTestFixturesRuntimeOnly").projectDependencyConfigurations())
            .containsExactly("apiRuntimeElements", "apiTestFixturesRuntimeElements")
        assertThat(project.configuration("domainTestFixturesApi").projectDependencyConfigurations()).isEmpty()
        assertThat(project.configuration("domainImplementation").projectDependencyConfigurations()).isEmpty()
        assertThat(project.configuration("domainApi").projectDependencyConfigurations()).isEmpty()
        assertThat(project.configuration("domainRuntimeOnly").projectDependencyConfigurations()).isEmpty()
    }

    @Test
    fun `it should add a test fixtures api dependency`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainTestFixturesApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainTestFixturesApi").projectDependencyConfigurations())
            .containsExactly("apiApiElements", "apiTestFixturesApiElements")
        assertThat(project.configuration("domainTestFixturesRuntimeOnly").projectDependencyConfigurations())
            .containsExactly("apiRuntimeElements", "apiTestFixturesRuntimeElements")
        assertThat(project.configuration("domainTestFixturesImplementation").projectDependencyConfigurations())
            .isEmpty()
    }

    @Test
    fun `it should add a test implementation dependency without touching the test fixtures`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainTestImplementation", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainTestImplementation").projectDependencyConfigurations())
            .containsExactly("apiApiElements", "apiTestFixturesApiElements")
        assertThat(project.configuration("domainTestRuntimeOnly").projectDependencyConfigurations())
            .containsExactly("apiRuntimeElements", "apiTestFixturesRuntimeElements")
        assertThat(project.configuration("domainTestFixturesImplementation").projectDependencyConfigurations())
            .isEmpty()
        assertThat(project.configuration("domainImplementation").projectDependencyConfigurations()).isEmpty()
    }

    @Test
    fun `it should only add the runtime leg to a test fixtures dependency on a target without test fixtures`() {
        val targetComponent = component(ComponentReference("api"), withTestFixturesSourceSet = false)
        val arciphantComponent = componentDependencyExtension(modules = listOf(examModule(targetComponent)))
        createComponent(name = "domain")

        project.dependencies.add("domainTestFixturesImplementation", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainTestFixturesImplementation").projectDependencyConfigurations())
            .containsExactly("apiApiElements")
        assertThat(project.configuration("domainTestFixturesRuntimeOnly").projectDependencyConfigurations())
            .containsExactly("apiRuntimeElements")
    }

    @Test
    fun `it should not complete hand-written project dependencies`() {
        componentDependencyExtension()
        createComponent(name = "domain")

        project.dependencies.add("domainApi", project.dependencies.project(":exam", "apiApiElements"))

        assertThat(project.configuration("domainApi").projectDependencyConfigurations())
            .containsExactly("apiApiElements")
        assertThat(project.configuration("domainRuntimeOnly").projectDependencyConfigurations()).isEmpty()
        assertThat(project.configuration("domainTestFixturesApi").projectDependencyConfigurations()).isEmpty()
    }

    @Test
    fun `it should not link test fixtures when the target component has no test fixtures source set`() {
        val targetComponent = component(ComponentReference("api"), withTestFixturesSourceSet = false)
        val arciphantComponent = componentDependencyExtension(modules = listOf(examModule(targetComponent)))
        createComponent(name = "domain")

        project.dependencies.add("domainApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainApi").projectDependencyConfigurations())
            .containsExactly("apiApiElements")
        assertThat(project.configuration("domainTestFixturesApi").projectDependencyConfigurations()).isEmpty()
    }

    @Test
    fun `it should not link test fixtures when the source component has no test fixtures source set`() {
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain", withTestFixturesSourceSet = false)

        project.dependencies.add("domainApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainApi").projectDependencyConfigurations())
            .containsExactly("apiApiElements")
    }

    @Test
    fun `it should fall back to the global test fixtures setting for the target component`() {
        val settings = sourceSetComponentSettings(withTestFixturesSourceSet = false)
        val arciphantComponent = componentDependencyExtension()
        createComponent(name = "domain", settings = settings, withTestFixturesSourceSet = true)

        project.dependencies.add("domainApi", arciphantComponent(module = "exam", component = "api"))

        assertThat(project.configuration("domainTestFixturesApi").projectDependencyConfigurations()).isEmpty()
    }

    @Test
    fun `it should reject an unknown target module`() {
        val arciphantComponent = componentDependencyExtension()

        assertThatThrownBy { arciphantComponent(module = "billing", component = "api") }
            .hasMessage("Arciphant configuration error: Module with name 'billing' does not exist.")
    }

    @Test
    fun `it should reject an unknown component of the target module`() {
        val arciphantComponent = componentDependencyExtension()

        assertThatThrownBy { arciphantComponent(module = "exam", component = "db") }
            .hasMessage("Arciphant configuration error: Component with name 'db' does not exist in module 'exam'.")
    }

    private val defaultModules = listOf(examModule(component(ComponentReference("api"))))

    private fun componentDependencyExtension(modules: List<Module> = defaultModules) =
        ComponentDependencyExtension(modules, registry, project.sourceSetLayoutComponentDependency())

    private fun createComponent(
        name: String,
        settings: SourceSetComponentSettings = defaultSettings,
        withTestFixturesSourceSet: Boolean? = null,
    ) = SourceSetFactory(project).createComponent(
        name = name,
        settings = settings,
        withTestFixturesSourceSet = withTestFixturesSourceSet,
    ).also {
        SourceSetLayoutComponentDependencyCompleter(project, registry, SourceSetDependencyFactory(project, settings))
            .register(it)
    }

    private fun examModule(vararg components: Component) = DomainModule(
        reference = ModuleReference(name = "exam"),
        components = components.toSet(),
    )

}
