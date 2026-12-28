package ch.ergon.arciphant.core.project

import ch.ergon.arciphant.core.ArciphantProjectExtension
import ch.ergon.arciphant.core.ComponentLayout.PROJECT
import ch.ergon.arciphant.core.GlobalSettingsRepository
import ch.ergon.arciphant.core.GradleFunctionalModuleProjectConfig
import ch.ergon.arciphant.core.GradleProjectPath
import ch.ergon.arciphant.core.model.BundleModule
import ch.ergon.arciphant.core.model.Component
import ch.ergon.arciphant.core.model.ComponentReference
import ch.ergon.arciphant.core.model.Dependency
import ch.ergon.arciphant.core.model.DependencyType
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import ch.ergon.arciphant.core.model.DomainModule
import ch.ergon.arciphant.core.model.LibraryModule
import ch.ergon.arciphant.core.model.Module
import ch.ergon.arciphant.core.model.ModuleReference
import ch.ergon.arciphant.core.model.Plugin
import ch.ergon.arciphant.core.model.component
import ch.ergon.arciphant.core.toProjectConfigs
import ch.ergon.arciphant.dsl.ArciphantDsl
import ch.ergon.arciphant.util.configuration
import ch.ergon.arciphant.util.projectDependencyConfigurations
import ch.ergon.arciphant.util.projectDependencyPaths
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.api.Project
import org.gradle.jvm.tasks.Jar
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ProjectLayoutConfigurerTest {

    private val root = ProjectBuilder.builder().withName("root").build()

    @Nested
    inner class ComponentDependencyTest {

        @Test
        fun `it should add an implementation dependency between components`() {
            val module = domainModule(
                component(ComponentReference("api")),
                component(
                    reference = ComponentReference("domain"),
                    dependsOn = setOf(Dependency(component = ComponentReference("api"), type = IMPLEMENTATION)),
                ),
            )
            val domainProject = javaProject(":module:domain")
            project(":module:api")

            configurer(module).configure(domainProject)

            assertThat(domainProject.configuration("implementation").projectDependencyPaths())
                .containsExactly(":module:api")
        }

        @Test
        fun `it should add an api dependency between components`() {
            val module = domainModule(
                component(ComponentReference("api")),
                component(
                    reference = ComponentReference("domain"),
                    dependsOn = setOf(Dependency(component = ComponentReference("api"), type = API)),
                ),
            )
            val domainProject = javaProject(":module:domain")
            project(":module:api")

            configurer(module).configure(domainProject)

            assertThat(domainProject.configuration("api").projectDependencyPaths())
                .containsExactly(":module:api")
        }
    }

    @Nested
    inner class LibraryDependencyTest {

        @Test
        fun `it should add an api dependency from a domain component to the same-named library component`() {
            val library = libraryModule(
                component(ComponentReference("domain")),
                component(ComponentReference("other")),
            )
            val module = domainModule(component(ComponentReference("domain")), usedLibraries = setOf(library.reference))
            val domainProject = javaProject(":module:domain")
            project(":library:domain")
            project(":library:other")

            configurer(module, library).configure(domainProject)

            assertThat(domainProject.configuration("api").projectDependencyPaths())
                .containsExactly(":library:domain")
        }

        @Test
        fun `it should not add library dependencies to a library module component`() {
            val library = libraryModule(component(ComponentReference("domain")))
            val libraryProject = javaProject(":library:domain")

            configurer(library).configure(libraryProject)

            assertThat(libraryProject.configuration("api").projectDependencyPaths()).isEmpty()
        }
    }

    @Nested
    inner class UsedLibrariesTest {

        @Test
        fun `it should wire a used library into the same-named components`() {
            val library = libraryModule(component(ComponentReference("api")), component(ComponentReference("bl")), name = "a")
            val module = domainModule(
                component(ComponentReference("api")),
                component(ComponentReference("bl")),
                name = "m",
                usedLibraries = setOf(library.reference),
            )
            val apiProject = javaProject(":m:api").also { it.pluginManager.apply("java-test-fixtures") }
            val blProject = javaProject(":m:bl").also { it.pluginManager.apply("java-test-fixtures") }
            project(":a:api")
            project(":a:bl")

            val configurer = configurer(module, library)
            configurer.configure(apiProject)
            configurer.configure(blProject)

            assertThat(apiProject.configuration("api").projectDependencyPaths()).containsExactly(":a:api")
            assertThat(apiProject.configuration("testFixturesApi").projectDependencyPaths()).contains(":a:api")
            assertThat(blProject.configuration("api").projectDependencyPaths()).containsExactly(":a:bl")
            assertThat(blProject.configuration("testFixturesApi").projectDependencyPaths()).contains(":a:bl")
        }

        @Test
        fun `it should not wire a library that the module does not use`() {
            val library = libraryModule(component(ComponentReference("api")), name = "a", optIn = true)
            val module = domainModule(component(ComponentReference("api")), name = "m")
            val apiProject = javaProject(":m:api")
            project(":a:api")

            configurer(module, library).configure(apiProject)

            assertThat(apiProject.configuration("api").projectDependencyPaths()).isEmpty()
        }

        @Test
        fun `it should wire a library into a library that uses it`() {
            val used = libraryModule(component(ComponentReference("api")), name = "a")
            val using = libraryModule(component(ComponentReference("api")), name = "b", usedLibraries = setOf(used.reference))
            val apiProject = javaProject(":b:api")
            project(":a:api")

            configurer(used, using).configure(apiProject)

            assertThat(apiProject.configuration("api").projectDependencyPaths()).containsExactly(":a:api")
        }

        @Test
        fun `it should skip components without a same-named component`() {
            val library = libraryModule(component(ComponentReference("api")), name = "a")
            val module = domainModule(
                component(ComponentReference("api")),
                component(ComponentReference("web")),
                name = "m",
                usedLibraries = setOf(library.reference),
            )
            val webProject = javaProject(":m:web")
            project(":a:api")

            configurer(module, library).configure(webProject)

            assertThat(webProject.configuration("api").projectDependencyPaths()).isEmpty()
        }
    }

    @Nested
    inner class PluginTest {

        @Test
        fun `it should apply the component plugin`() {
            val module = domainModule(
                component(reference = ComponentReference("domain"), plugin = Plugin(id = "jacoco")),
            )
            val domainProject = javaProject(":module:domain")

            configurer(module).configure(domainProject)

            assertThat(domainProject.pluginManager.hasPlugin("jacoco")).isTrue()
        }

        @Test
        fun `it should apply the bundle plugin`() {
            val bundle = bundleModule(plugin = Plugin(id = "jacoco"))
            val bundleProject = javaProject(":bundle")

            configurer(bundle).configure(bundleProject)

            assertThat(bundleProject.pluginManager.hasPlugin("jacoco")).isTrue()
        }
    }

    @Nested
    inner class TestFixturesTest {

        @Test
        fun `it should mirror an api component dependency to the api scope of the test fixtures`() {
            val module = moduleWithDomainDependingOnApi(type = API)
            val domainProject = javaProject(":module:domain")
            domainProject.pluginManager.apply("java-test-fixtures")
            project(":module:api")

            configurer(module).configure(domainProject)

            assertThat(domainProject.configuration("testFixturesApi").projectDependencyPaths())
                .contains(":module:api")
            assertThat(domainProject.configuration("testFixturesImplementation").projectDependencyPaths())
                .doesNotContain(":module:api")
        }

        @Test
        fun `it should mirror an implementation component dependency to the implementation scope of the test fixtures`() {
            val module = moduleWithDomainDependingOnApi(type = IMPLEMENTATION)
            val domainProject = javaProject(":module:domain")
            domainProject.pluginManager.apply("java-test-fixtures")
            project(":module:api")

            configurer(module).configure(domainProject)

            assertThat(domainProject.configuration("testFixturesImplementation").projectDependencyPaths())
                .contains(":module:api")
            assertThat(domainProject.configuration("testFixturesApi").projectDependencyPaths())
                .doesNotContain(":module:api")
        }

        @Test
        fun `it should give the tests access to the fixtures of an implementation component dependency`() {
            val module = moduleWithDomainDependingOnApi(type = IMPLEMENTATION)
            val domainProject = javaProject(":module:domain")
            domainProject.pluginManager.apply("java-test-fixtures")
            project(":module:api")

            configurer(module).configure(domainProject)

            assertThat(domainProject.configuration("testImplementation").projectDependencyPaths())
                .contains(":module:api")
        }

        @Test
        fun `it should defer the test fixtures dependency until the java-test-fixtures plugin is applied`() {
            val module = moduleWithDomainDependingOnApi(type = IMPLEMENTATION)
            val domainProject = javaProject(":module:domain")
            project(":module:api")

            configurer(module).configure(domainProject)

            assertThat(domainProject.configurations.findByName("testFixturesImplementation")).isNull()

            domainProject.pluginManager.apply("java-test-fixtures")

            assertThat(domainProject.configuration("testFixturesImplementation").projectDependencyPaths())
                .contains(":module:api")
        }

        private fun moduleWithDomainDependingOnApi(type: DependencyType) = domainModule(
            component(ComponentReference("api")),
            component(
                reference = ComponentReference("domain"),
                dependsOn = setOf(Dependency(component = ComponentReference("api"), type = type)),
            ),
        )
    }

    @Nested
    inner class ArchiveBaseNameTest {

        @Test
        fun `it should qualify the jar archive base name with the module name`() {
            val module = domainModule(component(ComponentReference("domain")))
            val domainProject = javaProject(":module:domain")

            configurer(module).configure(domainProject)

            assertThat(domainProject.jarTask().archiveBaseName.get()).isEqualTo("module-domain")
        }

        @Test
        fun `it should keep the default archive base name when disabled`() {
            val module = domainModule(component(ComponentReference("domain")))
            val domainProject = javaProject(":module:domain")

            configurer(module) { disableQualifiedArchiveBaseName() }.configure(domainProject)

            assertThat(domainProject.jarTask().archiveBaseName.get()).isEqualTo("domain")
        }

        private fun Project.jarTask() = tasks.withType(Jar::class.java).getByName("jar")
    }

    @Nested
    inner class BundleModuleTest {

        @Test
        fun `it should depend on every component project of an included module`() {
            val module = domainModule(
                component(ComponentReference("domain")),
                component(ComponentReference("api")),
            )
            val bundle = bundleModule(module.reference)
            val bundleProject = javaProject(":bundle")
            project(":module:domain")
            project(":module:api")

            configurer(module, bundle).configure(bundleProject)

            assertThat(bundleProject.configuration("implementation").projectDependencyPaths())
                .containsExactlyInAnyOrder(":module:domain", ":module:api")
        }

        @Test
        fun `it should not depend on components of modules that are not included`() {
            val included = domainModule(component(ComponentReference("domain")), name = "included")
            val excluded = domainModule(component(ComponentReference("domain")), name = "excluded")
            val bundle = bundleModule(included.reference)
            val bundleProject = javaProject(":bundle")
            project(":included:domain")
            project(":excluded:domain")

            configurer(included, excluded, bundle).configure(bundleProject)

            assertThat(bundleProject.configuration("implementation").projectDependencyPaths())
                .containsExactly(":included:domain")
        }

        @Test
        fun `it should depend on an included bundle`() {
            val module = domainModule(component(ComponentReference("domain")))
            val coreBundle = bundleModule(module.reference, name = "core")
            val appBundle = bundleModule(coreBundle.reference, name = "app")
            val appProject = javaProject(":app")
            project(":core")
            project(":module:domain")

            configurer(module, coreBundle, appBundle).configure(appProject)

            assertThat(appProject.configuration("implementation").projectDependencyPaths())
                .containsExactly(":core")
        }

        @Test
        fun `it should give the tests access to the test fixtures of every component of an included module`() {
            val module = domainModule(
                component(ComponentReference("domain")),
                component(ComponentReference("api")),
            )
            val bundle = bundleModule(module.reference)
            val bundleProject = javaProject(":bundle")
            project(":module:domain")
            project(":module:api")

            configurer(module, bundle).configure(bundleProject)

            val testImplementation = bundleProject.configuration("testImplementation")
            assertThat(testImplementation.projectDependencyPaths())
                .containsExactlyInAnyOrder(":module:domain", ":module:api")
            assertThat(testImplementation.projectDependencyConfigurations())
                .containsOnly(BUNDLE_TEST_FIXTURES_ELEMENTS)
        }

        @Test
        fun `it should give the tests access to the test fixtures of the modules of an included bundle`() {
            val module = domainModule(component(ComponentReference("domain")))
            val coreBundle = bundleModule(module.reference, name = "core")
            val appBundle = bundleModule(coreBundle.reference, name = "app")
            val appProject = javaProject(":app")
            project(":core")
            project(":module:domain")

            configurer(module, coreBundle, appBundle).configure(appProject)

            assertThat(appProject.configuration("testImplementation").projectDependencyPaths())
                .containsExactly(":module:domain")
        }

        @Test
        fun `it should not mirror the bundle dependencies to the test fixtures of the bundle`() {
            val module = domainModule(component(ComponentReference("domain")))
            val bundle = bundleModule(module.reference)
            val bundleProject = javaProject(":bundle")
            bundleProject.pluginManager.apply("java-test-fixtures")
            project(":module:domain")

            configurer(module, bundle).configure(bundleProject)

            assertThat(bundleProject.configuration("testFixturesImplementation").projectDependencyPaths()).isEmpty()
        }

        @Test
        fun `it should provide the test fixtures of a component for bundles once the java-test-fixtures plugin is applied`() {
            val module = domainModule(component(ComponentReference("domain")))
            val componentProject = javaProject(":module:domain")

            configurer(module).configure(componentProject)

            val elements = componentProject.configuration(BUNDLE_TEST_FIXTURES_ELEMENTS)
            assertThat(elements.isCanBeConsumed).isTrue()
            assertThat(elements.isCanBeResolved).isFalse()
            assertThat(elements.dependencies).isEmpty()

            componentProject.pluginManager.apply("java-test-fixtures")

            assertThat(elements.projectDependencyPaths()).containsExactly(":module:domain")
        }

        @Test
        fun `it should provide the component dependency notation in bundle projects without completion`() {
            val module = domainModule(component(ComponentReference("domain")))
            val library = libraryModule(component(ComponentReference("api")))
            val bundle = bundleModule(module.reference)
            val bundleProject = javaProject(":bundle").also { it.pluginManager.apply("java-test-fixtures") }
            javaProject(":module:domain")
            javaProject(":library:api")
            configurer(module, library, bundle).configure(bundleProject)

            val notation = bundleProject.extensions.getByType(ArciphantProjectExtension::class.java)
                .component(module = "library", component = "api")
            bundleProject.dependencies.add("implementation", notation)

            assertThat(bundleProject.configuration("implementation").projectDependencyPaths())
                .containsExactly(":module:domain", ":library:api")
            listOf("testFixturesApi", "testFixturesImplementation", "testImplementation").forEach {
                assertThat(bundleProject.configuration(it).projectDependencyPaths()).doesNotContain(":library:api")
            }
        }
    }

    @Nested
    inner class ProjectConfigTest {

        @Test
        fun `it should ignore projects that are not managed by arciphant`() {
            val module = domainModule(component(ComponentReference("domain")))
            val otherProject = javaProject(":other")

            configurer(module).configure(otherProject)

            assertThat(otherProject.configuration("implementation").dependencies).isEmpty()
        }

        @Test
        fun `it should provide the component dependency notation in unmanaged projects without completion`() {
            val module = domainModule(component(ComponentReference("api")))
            javaProject(":module:api")
            val otherProject = javaProject(":other").also { it.pluginManager.apply("java-test-fixtures") }
            configurer(module).configure(otherProject)

            val notation = otherProject.extensions.getByType(ArciphantProjectExtension::class.java)
                .component(module = "module", component = "api")
            otherProject.dependencies.add("implementation", notation)

            assertThat(otherProject.configuration("implementation").projectDependencyPaths())
                .containsExactly(":module:api")
            // the java-test-fixtures plugin itself adds the project's own test fixtures to 'testImplementation'
            listOf("testFixturesApi", "testFixturesImplementation", "testImplementation").forEach {
                assertThat(otherProject.configuration(it).projectDependencyPaths()).doesNotContain(":module:api")
            }
        }

        @Test
        fun `it should explain the missing api configuration when java-library is not applied`() {
            val module = domainModule(
                component(ComponentReference("api")),
                component(
                    reference = ComponentReference("domain"),
                    dependsOn = setOf(Dependency(component = ComponentReference("api"), type = API)),
                ),
            )
            // plain 'java' plugin: the 'api' configuration requires the java-library plugin
            val domainProject = project(":module:domain").also { it.pluginManager.apply("java") }
            project(":module:api")

            assertThatThrownBy { configurer(module).configure(domainProject) }
                .hasMessageContaining("configuration 'api' does not exist in project ':module:domain'")
                .hasMessageContaining("'java-library' additionally provides 'api'")
        }

        @Test
        fun `it should fail for a functional module project`() {
            val module = domainModule(component(ComponentReference("domain")))
            val configurer = ProjectLayoutConfigurer(
                settings(),
                listOf(GradleFunctionalModuleProjectConfig(GradleProjectPath.of(listOf("module")), module)),
            )
            val moduleProject = javaProject(":module")

            assertThatThrownBy { configurer.configure(moduleProject) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("unexpected functional module project ':module'")
        }
    }

    private fun javaProject(path: String) = project(path).also { it.pluginManager.apply("java-library") }

    private fun project(path: String): Project =
        path.split(":").filter { it.isNotEmpty() }.fold(root) { parent, name ->
            parent.childProjects[name] ?: ProjectBuilder.builder().withName(name).withParent(parent).build()
        }

    private fun configurer(vararg modules: Module, configure: ArciphantDsl.() -> Unit = {}) =
        ProjectLayoutConfigurer(settings(configure), modules.flatMap { it.toProjectConfigs(PROJECT) })

    private fun settings(configure: ArciphantDsl.() -> Unit = {}) =
        GlobalSettingsRepository(ArciphantDsl().apply(configure)).load()

    private fun domainModule(
        vararg components: Component,
        name: String = "module",
        usedLibraries: Set<ModuleReference> = emptySet(),
    ) = DomainModule(
        reference = ModuleReference(name = name),
        components = components.toSet(),
        usedLibraries = usedLibraries,
    )

    private fun libraryModule(
        vararg components: Component,
        name: String = "library",
        usedLibraries: Set<ModuleReference> = emptySet(),
        optIn: Boolean = false,
    ) = LibraryModule(
        reference = ModuleReference(name = name),
        components = components.toSet(),
        usedLibraries = usedLibraries,
        optIn = optIn,
    )

    private fun bundleModule(vararg includes: ModuleReference, name: String = "bundle", plugin: Plugin? = null) =
        BundleModule(
            reference = ModuleReference(name = name),
            plugin = plugin,
            includes = includes.toSet(),
        )
}
