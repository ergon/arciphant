package ch.ergon.arciphant.dsl

import ch.ergon.arciphant.core.ModuleRepository
import ch.ergon.arciphant.core.model.*
import ch.ergon.arciphant.core.model.DependencyType.API
import ch.ergon.arciphant.core.model.DependencyType.IMPLEMENTATION
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class ArciphantDslTest {

    private val dsl = ArciphantDsl()
    private val moduleRepository = ModuleRepository(dsl)

    @Nested
    inner class ComponentsTest {

        private val component = "my-component"
        private val duplicateComponentNameMessage =
            "Arciphant configuration error: Component with name '$component' has already been declared. Use 'extendComponent' instead of 'createComponent' to extend an existing component."

        private val component1a = ComponentReference("component1a")
        private val component1b = ComponentReference("component1b")
        private val component2a = ComponentReference("component2a")
        private val component2b = ComponentReference("component2b")
        private val component3a = ComponentReference("component3a")
        private val component3b = ComponentReference("component3b")

        @Test
        fun `it should merge components of templates and module itself`() {
            with(dsl) {
                val template1 = template()
                    .createComponent(component1a.name)
                    .createComponent(component1b.name)
                val template2 = template()
                    .createComponent(component2a.name)
                    .createComponent(component2b.name)
                module(name = "module", templates = setOf(template1, template2))
                    .createComponent(component3a.name)
                    .createComponent(component3b.name)
            }

            val module = moduleRepository.loadSingleModule()

            assertThat(module.components.map { it.reference }).containsExactlyInAnyOrder(
                component1a, component1b, component2a, component2b, component3a, component3b
            )
        }

        @Test
        fun `it should support multiple extends`() {
            with(dsl) {
                val template1 = template()
                    .createComponent(component1a.name)
                    .createComponent(component1b.name)
                val template2 = template()
                    .createComponent(component2a.name)
                    .createComponent(component2b.name)
                val template = template(extends = listOf(template1, template2))
                    .createComponent(component3a.name)
                    .createComponent(component3b.name)
                module(name = "module", templates = setOf(template))
            }

            val module = moduleRepository.loadSingleModule()

            assertThat(module.components.map { it.reference }).containsExactlyInAnyOrder(
                component1a, component1b, component2a, component2b, component3a, component3b
            )
        }

        @Test
        fun `it should not allow duplicate component names in same module`() {
            with(dsl) {
                module(name = "module")
                    .createComponent(component)
                    .createComponent(component)
            }

            val exception = assertThrows<IllegalArgumentException> {
                moduleRepository.load()
            }

            assertThat(exception.message).isEqualTo(duplicateComponentNameMessage)
        }

        @Test
        fun `it should not allow component name that is already present in template`() {
            with(dsl) {
                val baseTemplate = template()
                    .createComponent(component)
                module(name = "module", template = baseTemplate)
                    .createComponent(component)
            }

            val exception = assertThrows<IllegalArgumentException> {
                moduleRepository.load()
            }

            assertThat(exception.message).isEqualTo(duplicateComponentNameMessage)
        }

        @Test
        fun `it should not allow component name that is already present in extended template`() {
            with(dsl) {
                val baseTemplate = template()
                    .createComponent(component)
                val template = template(extends = baseTemplate)
                    .createComponent(component)
                module(name = "module", templates = setOf(template))
            }

            val exception = assertThrows<IllegalArgumentException> {
                moduleRepository.load()
            }

            assertThat(exception.message).isEqualTo(duplicateComponentNameMessage)
        }

        @Test
        fun `it should not allow multiple component extension in same module`() {
            with(dsl) {

                val template = template()
                    .createComponent(component)

                val exception = assertThrows<IllegalArgumentException> {
                    module(name = "module", template = template)
                        .extendComponent(component)
                        .extendComponent(component)
                }

                assertThat(exception.message).isEqualTo("Arciphant configuration error: Component '$component' has already been extended in the current context.")
            }
        }

        @Test
        fun `it should not allow extending a component that does not exist`() {
            with(dsl) {
                module(name = "module")
                    .extendComponent(component)
            }

            val exception = assertThrows<IllegalArgumentException> {
                moduleRepository.load()
            }

            assertThat(exception.message).isEqualTo("Arciphant configuration error: Component with name '$component' does not exist. Use 'createComponent' instead of 'extendComponent' to create a new component.")
        }

        @Test
        fun `it should override plugin when extending a component`() {
            with(dsl) {
                val template = template()
                    .createComponent(name = component, plugin = "template-plugin", dependencies = setOf("other"))
                module(name = "module", template = template)
                    .extendComponent(name = component, plugin = "module-plugin")
            }

            val extendedComponent = moduleRepository.loadSingleModule().components.single()

            assertThat(extendedComponent.plugin).isEqualTo(Plugin("module-plugin"))
            assertThat(extendedComponent.dependsOn.map { it.component.name }).containsExactly("other")
        }

        @Test
        fun `it should keep plugin when extending a component without plugin`() {
            with(dsl) {
                val template = template()
                    .createComponent(name = component, plugin = "template-plugin")
                module(name = "module", template = template)
                    .extendComponent(name = component, dependencies = setOf("other"))
            }

            val extendedComponent = moduleRepository.loadSingleModule().components.single()

            assertThat(extendedComponent.plugin).isEqualTo(Plugin("template-plugin"))
        }

        @Test
        fun `it should apply plugin override of the most specific extension`() {
            with(dsl) {
                val baseTemplate = template()
                    .createComponent(name = component, plugin = "base-plugin")
                val template = template(extends = baseTemplate)
                    .extendComponent(name = component, plugin = "template-plugin")
                module(name = "module", template = template)
                    .extendComponent(name = component, plugin = "module-plugin")
            }

            val extendedComponent = moduleRepository.loadSingleModule().components.single()

            assertThat(extendedComponent.plugin).isEqualTo(Plugin("module-plugin"))
        }
    }

    @Nested
    inner class NameVerificationTest {
        @Test
        fun `it should prevent component name with whitespaces`() {
            with(dsl) {

                val exception = assertThrows<IllegalArgumentException> {
                    template()
                        .createComponent("my component")
                }

                assertThat(exception.message).isEqualTo("Arciphant configuration error: component name must not contain whitespaces")
            }
        }

        @Test
        fun `it should prevent empty component name`() {
            with(dsl) {

                assertDoesNotThrow {
                    template()
                        .createComponent("")
                }
            }
        }

        @Test
        fun `it should prevent library name with whitespaces`() {
            with(dsl) {

                val exception = assertThrows<IllegalArgumentException> {
                    library("my library")
                }

                assertThat(exception.message).isEqualTo("Arciphant configuration error: library name must not contain whitespaces")
            }
        }

        @Test
        fun `it should accept empty library name`() {
            with(dsl) {

                assertDoesNotThrow {
                    library("")
                }
            }
        }

        @Test
        fun `it should prevent module name with whitespaces`() {
            with(dsl) {

                val exception = assertThrows<IllegalArgumentException> {
                    module("my module")
                }

                assertThat(exception.message).isEqualTo("Arciphant configuration error: module name must not contain whitespaces")
            }
        }

        @Test
        fun `it should accept empty module name`() {
            with(dsl) {

                assertDoesNotThrow {
                    module("")
                }
            }
        }
    }

    @Nested
    inner class DependenciesTest {
        private val sourceComponent = "sourceComponent"
        private val targetComponent1a = "targetComponent1a"
        private val targetComponent1b = "targetComponent1b"
        private val targetComponent2 = "targetComponent2"
        private val targetComponent3a = "targetComponent3a"
        private val targetComponent3b = "targetComponent3b"

        @Test
        fun `it should apply dependency type`() {
            with(dsl) {
                module(name = "module")
                    .createComponent(
                        name = sourceComponent,
                        apiDependencies = setOf(targetComponent3a),
                        dependencies = setOf(targetComponent3b)
                    )
            }

            val component = moduleRepository.loadSingleComponent()

            assertThat(component.dependsOn).containsExactlyInAnyOrder(
                Dependency(component = ComponentReference(targetComponent3a), type = API),
                Dependency(component = ComponentReference(targetComponent3b), type = IMPLEMENTATION),
            )

        }

        @Test
        fun `it should map friend dependencies to implementation dependencies with friend flag`() {
            with(dsl) {
                sourceSetComponentLayout()
                module(name = "module")
                    .createComponent(
                        name = sourceComponent,
                        apiDependencies = setOf(targetComponent3a),
                        friendDependencies = setOf(targetComponent3a, targetComponent3b),
                    )
            }

            val component = moduleRepository.loadSingleComponent()

            assertThat(component.dependsOn).containsExactlyInAnyOrder(
                Dependency(component = ComponentReference(targetComponent3a), type = API),
                Dependency(component = ComponentReference(targetComponent3a), type = IMPLEMENTATION, friend = true),
                Dependency(component = ComponentReference(targetComponent3b), type = IMPLEMENTATION, friend = true),
            )
        }

        @Test
        fun `it should add friend dependencies when extending a component`() {
            with(dsl) {
                sourceSetComponentLayout()
                val template = template().createComponent(name = sourceComponent)
                module(name = "module", template = template)
                    .extendComponent(name = sourceComponent, friendDependencies = setOf(targetComponent2))
            }

            val component = moduleRepository.loadSingleComponent()

            assertThat(component.dependsOn).containsExactly(
                Dependency(component = ComponentReference(targetComponent2), type = IMPLEMENTATION, friend = true),
            )
        }

        @Test
        fun `it should merge dependencies`() {
            with(dsl) {
                val template1 = template()
                    .createComponent(name = sourceComponent, dependencies = setOf(targetComponent1a, targetComponent1b))
                val template2 = template(extends = template1)
                    .extendComponent(name = sourceComponent, dependencies = setOf(targetComponent2))
                module(name = "module", templates = setOf(template2))
                    .extendComponent(name = sourceComponent, dependencies = setOf(targetComponent3a, targetComponent3b))
            }

            val component = moduleRepository.loadSingleComponent()

            assertThat(component.dependsOn.map { it.component.name }).containsExactlyInAnyOrder(
                targetComponent1a, targetComponent1b, targetComponent2, targetComponent3a, targetComponent3b,
            )
        }
    }

    @Nested
    inner class SourceSetConfigurationTest {

        @Test
        fun `it should accept 'plugin' for source set layout`() {
            with(dsl) {
                sourceSetComponentLayout()
                module(name = "module").createComponent(name = "domain", plugin = "domain-plugin")
            }

            val component = moduleRepository.loadSingleComponent()

            assertThat(component.plugin).isEqualTo(Plugin("domain-plugin"))
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `it should reject 'withTestSourceSet' for project layout`(value: Boolean) {
            with(dsl) {
                module(name = "module").createComponent(name = "domain", withTestSourceSet = value)
            }

            val exception = assertThrows<IllegalArgumentException> { moduleRepository.load() }

            assertThat(exception.message).isEqualTo(
                "Arciphant configuration error: 'withTestSourceSet' cannot be configured for component layout 'PROJECT'"
            )
        }

        @Test
        fun `it should reject 'friendDependencies' for project layout`() {
            with(dsl) {
                module(name = "module")
                    .createComponent(name = "domain")
                    .createComponent(name = "application", friendDependencies = setOf("domain"))
            }

            val exception = assertThrows<IllegalArgumentException> { moduleRepository.load() }

            assertThat(exception.message).isEqualTo(
                "Arciphant configuration error: 'friendDependencies' cannot be configured for component layout 'PROJECT'"
            )
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `it should reject 'withTestFixturesSourceSet' for project layout`(value: Boolean) {
            with(dsl) {
                module(name = "module").createComponent(name = "domain", withTestFixturesSourceSet = value)
            }

            val exception = assertThrows<IllegalArgumentException> { moduleRepository.load() }

            assertThat(exception.message).isEqualTo(
                "Arciphant configuration error: 'withTestFixturesSourceSet' cannot be configured for component layout 'PROJECT'"
            )
        }

    }

    @Nested
    inner class BundlesTest {

        @Test
        fun `it should include all functional modules in a bundle by default`() {
            with(dsl) {
                val template = template().createComponent(name = "domain")
                library(name = "shared", template = template)
                module(name = "orders", template = template)
                bundle(name = "app")
            }

            val bundle = moduleRepository.load().filterIsInstance<BundleModule>().single()

            assertThat(bundle.includes.map { it.name }).containsExactlyInAnyOrder("shared", "orders")
        }

        @Test
        fun `it should accept 'plugin' for bundles in source set layout`() {
            with(dsl) {
                sourceSetComponentLayout()
                module(name = "module").createComponent(name = "domain")
                bundle(name = "app", plugin = "bundle-plugin")
            }

            val bundle = moduleRepository.load().filterIsInstance<BundleModule>().single()

            assertThat(bundle.plugin).isEqualTo(Plugin("bundle-plugin"))
        }
    }

    @Nested
    inner class ModuleDeclarationTest {

        @Test
        fun `it should not allow duplicate module names`() {
            with(dsl) {
                module(name = "orders").createComponent(name = "domain")
                module(name = "orders").createComponent(name = "web")
            }

            val exception = assertThrows<IllegalArgumentException> { moduleRepository.load() }

            assertThat(exception.message).isEqualTo(
                "Arciphant configuration error: Module with name 'orders' has already been declared."
            )
        }

        @Test
        fun `it should not allow a bundle with the name of a module`() {
            with(dsl) {
                module(name = "orders").createComponent(name = "domain")
                bundle(name = "orders")
            }

            val exception = assertThrows<IllegalArgumentException> { moduleRepository.load() }

            assertThat(exception.message).isEqualTo(
                "Arciphant configuration error: Module with name 'orders' has already been declared."
            )
        }

        @Test
        fun `it should allow the same module name under different base paths`() {
            with(dsl) {
                module(name = "orders", basePath = "backend").createComponent(name = "domain")
                module(name = "orders", basePath = "frontend").createComponent(name = "domain")
            }

            assertDoesNotThrow { moduleRepository.load() }
        }
    }

    @Nested
    inner class ProjectDirTest {

        @Test
        fun `it should carry the project directory of a module`() {
            with(dsl) { module(name = "orders", projectDir = "services/orders").createComponent("domain") }

            assertThat(moduleRepository.load().single().projectDir).isEqualTo("services/orders")
        }

        @ParameterizedTest
        @ValueSource(strings = ["", " "])
        fun `it should reject a blank project directory`(projectDir: String) {
            assertThatThrownBy { dsl.module(name = "orders", projectDir = projectDir) }.hasMessage(
                "Arciphant configuration error: Project directory of module 'orders' must not be blank."
            )
        }

        @Test
        fun `it should keep the plugin as third positional parameter of a bundle`() {
            with(dsl) { bundle("app", "backend", "my.plugin") }

            val bundle = moduleRepository.load().single() as BundleModule

            assertThat(bundle.plugin).isEqualTo(Plugin("my.plugin"))
            assertThat(bundle.projectDir).isNull()
        }
    }

    @Nested
    inner class ExposedTest {

        @Test
        fun `it should expose a component by default`() {
            with(dsl) { module(name = "orders").createComponent("api") }

            assertThat(moduleRepository.loadSingleComponent().exposed).isTrue()
        }

        @Test
        fun `it should hide a component`() {
            with(dsl) { module(name = "orders").createComponent("bl", exposed = false) }

            assertThat(moduleRepository.loadSingleComponent().exposed).isFalse()
        }

        @Test
        fun `it should keep the exposure when a component is extended without it`() {
            with(dsl) {
                val template = template().createComponent("bl", exposed = false)
                module(name = "orders", template = template)
                    .extendComponent("bl", dependencies = setOf("api"))
            }

            assertThat(moduleRepository.loadSingleComponent().exposed).isFalse()
        }

        @Test
        fun `it should override the exposure when a component is extended with it`() {
            with(dsl) {
                val template = template().createComponent("bl", exposed = false)
                module(name = "orders", template = template)
                    .extendComponent("bl", exposed = true)
            }

            assertThat(moduleRepository.loadSingleComponent().exposed).isTrue()
        }

        @Test
        fun `it should reject an exposed component with an api dependency on a hidden component`() {
            with(dsl) {
                module(name = "orders")
                    .createComponent("bl", exposed = false)
                    .createComponent("api", apiDependencies = setOf("bl"))
            }

            assertThatThrownBy { moduleRepository.load() }.hasMessage(
                "Arciphant configuration error: Component 'api' of module 'orders' is exposed but has an api dependency on component 'bl', which is not exposed."
            )
        }

        @Test
        fun `it should accept an implementation dependency of an exposed component on a hidden component`() {
            with(dsl) {
                module(name = "orders")
                    .createComponent("bl", exposed = false)
                    .createComponent("api", dependencies = setOf("bl"))
            }

            assertDoesNotThrow { moduleRepository.load() }
        }

        @Test
        fun `it should accept an api dependency of a hidden component on a hidden component`() {
            with(dsl) {
                module(name = "orders")
                    .createComponent("bl", exposed = false)
                    .createComponent("persistence", apiDependencies = setOf("bl"), exposed = false)
            }

            assertDoesNotThrow { moduleRepository.load() }
        }
    }

    @Nested
    inner class LibrariesTest {

        private val a = ModuleReference(name = "a")
        private val b = ModuleReference(name = "b")

        private val layers = dsl.template().createComponent("api")

        private fun library(name: String, optIn: Boolean = false) =
            dsl.library(name = name, template = layers, optIn = optIn)

        private fun module(template: ModuleTemplateBuilder = layers) = dsl.module(name = "m", template = template)

        private fun usedLibrariesOf(moduleName: String) = moduleRepository.load()
            .filterIsInstance<FunctionalModule>()
            .single { it.reference.name == moduleName }
            .usedLibraries

        private fun assertConfigurationError(message: String) {
            assertThatThrownBy { moduleRepository.load() }.hasMessage("Arciphant configuration error: $message")
        }

        @Test
        fun `it should use every library without optIn in a domain module`() {
            library("a")
            module()

            assertThat(usedLibrariesOf("m")).containsExactly(a)
        }

        @Test
        fun `it should not use a library with optIn in a domain module`() {
            library("a", optIn = true)
            module()

            assertThat(usedLibrariesOf("m")).isEmpty()
        }

        @Test
        fun `it should use the libraries that a module names`() {
            val libraryA = library("a", optIn = true)
            module().usesLibraries(libraryA)

            assertThat(usedLibrariesOf("m")).containsExactly(a)
        }

        @Test
        fun `it should use the libraries of a template and of the templates it extends`() {
            val libraryA = library("a", optIn = true)
            val libraryB = library("b", optIn = true)
            val template1 = dsl.template().usesLibraries(libraryA)
            val template2 = dsl.template(extends = template1).createComponent("api").usesLibraries(libraryB)
            module(template = template2)

            assertThat(usedLibrariesOf("m")).containsExactlyInAnyOrder(a, b)
        }

        @Test
        fun `it should add up several calls`() {
            val libraryA = library("a", optIn = true)
            val libraryB = library("b", optIn = true)
            module().usesLibraries(libraryA).usesLibraries(libraryB)

            assertThat(usedLibrariesOf("m")).containsExactlyInAnyOrder(a, b)
        }

        @Test
        fun `it should accept a library without optIn that a module names`() {
            val libraryA = library("a")
            module().usesLibraries(libraryA)

            assertThat(usedLibrariesOf("m")).containsExactly(a)
        }

        @Test
        fun `it should not use a library without optIn in another library`() {
            library("a")
            library("b")

            assertThat(usedLibrariesOf("b")).isEmpty()
        }

        @Test
        fun `it should let a library use a library`() {
            val libraryA = library("a", optIn = true)
            library("b", optIn = true).usesLibraries(libraryA)

            assertThat(usedLibrariesOf("b")).containsExactly(a)
        }

        @Test
        fun `it should reject a module that is not a library`() {
            val x = dsl.module(name = "x")
            module().usesLibraries(x)

            assertConfigurationError("Module 'm' uses 'x', which is not a library.")
        }

        @Test
        fun `it should reject a library that uses itself`() {
            val libraryA = library("a", optIn = true)
            layers.usesLibraries(libraryA)

            assertConfigurationError("Library 'a' uses itself.")
        }

        @Test
        fun `it should reject a cycle of libraries`() {
            val libraryB = library("b", optIn = true)
            val libraryA = library("a", optIn = true)
            libraryA.usesLibraries(libraryB)
            libraryB.usesLibraries(libraryA)

            assertConfigurationError("Libraries use each other in a cycle: a -> b -> a.")
        }

        @Test
        fun `it should reject a library without a common component name`() {
            val libraryA = library("a")
            dsl.module(name = "m").createComponent("web").usesLibraries(libraryA)

            assertConfigurationError("Module 'm' and library 'a' have no component name in common.")
        }

        @Nested
        inner class HiddenLibraryComponentTest {

            private val hiddenPersistence = dsl.template()
                .createComponent("api")
                .createComponent("persistence", exposed = false)
            private val exposedPersistence = dsl.template()
                .createComponent("api")
                .createComponent("persistence")

            @Test
            fun `it should reject an exposed component over a hidden component of a library that the module names`() {
                val libraryA = dsl.library(name = "a", template = hiddenPersistence, optIn = true)
                dsl.module(name = "m", template = exposedPersistence).usesLibraries(libraryA)

                assertConfigurationError(
                    "Component 'persistence' of module 'm' is exposed but uses component 'persistence' of library 'a', which is not exposed."
                )
            }

            @Test
            fun `it should reject an exposed component over a hidden component of a library that all modules use`() {
                dsl.library(name = "a", template = hiddenPersistence)
                dsl.module(name = "m", template = exposedPersistence)

                assertConfigurationError(
                    "Component 'persistence' of module 'm' is exposed but uses component 'persistence' of library 'a', which is not exposed."
                )
            }

            @Test
            fun `it should reject an exposed component of a library over a hidden component of a library it uses`() {
                val libraryA = dsl.library(name = "a", template = hiddenPersistence, optIn = true)
                dsl.library(name = "b", template = exposedPersistence, optIn = true).usesLibraries(libraryA)

                assertConfigurationError(
                    "Component 'persistence' of library 'b' is exposed but uses component 'persistence' of library 'a', which is not exposed."
                )
            }

            @Test
            fun `it should accept a hidden component over a hidden component of a used library`() {
                val libraryA = dsl.library(name = "a", template = hiddenPersistence, optIn = true)
                dsl.module(name = "m", template = hiddenPersistence).usesLibraries(libraryA)

                assertThat(usedLibrariesOf("m")).containsExactly(a)
            }

            @Test
            fun `it should accept a hidden component over an exposed component of a used library`() {
                val libraryA = dsl.library(name = "a", template = exposedPersistence, optIn = true)
                dsl.module(name = "m", template = hiddenPersistence).usesLibraries(libraryA)

                assertThat(usedLibrariesOf("m")).containsExactly(a)
            }

            @Test
            fun `it should accept an exposed component over a hidden component of a library that the module does not use`() {
                dsl.library(name = "a", template = hiddenPersistence, optIn = true)
                dsl.module(name = "m", template = exposedPersistence)

                assertThat(usedLibrariesOf("m")).isEmpty()
            }

            @Test
            fun `it should accept a hidden library component without a same-named component in the module`() {
                val libraryA = dsl.library(name = "a", template = hiddenPersistence, optIn = true)
                dsl.module(name = "m").createComponent("api").usesLibraries(libraryA)

                assertThat(usedLibrariesOf("m")).containsExactly(a)
            }
        }
    }

    @Nested
    inner class CompleteExampleTest {
        private val path = emptyList<String>()

        private val sharedModuleRef = ModuleReference(name = "shared")
        private val customerModuleRef = ModuleReference(name = "customer")
        private val orderModuleRef = ModuleReference(name = "order")
        private val inventoryModuleRef = ModuleReference(name = "inventory")
        private val orderingModuleRef = ModuleReference(name = "ordering")
        private val appModuleRef = ModuleReference(name = "app")

        private val baseComponentRef = ComponentReference("base")
        private val domainComponentRef = ComponentReference("domain")
        private val dbComponentRef = ComponentReference("db")
        private val webApiComponentRef = ComponentReference("web-api")
        private val webComponentRef = ComponentReference("web")
        private val externalApiComponentRef = ComponentReference("external-api")

        private val domainPlugin = Plugin("domain-plugin")
        private val dbPlugin = Plugin("db-plugin")
        private val bundlePlugin = Plugin("bundle-plugin")

        @Test
        fun testDsl() {
            with(dsl) {
                val common = template()
                    .createComponent(name = "domain", plugin = domainPlugin.id)
                    .createComponent(name = "db", plugin = dbPlugin.id, dependencies = setOf("domain"))
                val web = template()
                    .createComponent(name = "web-api")
                    .createComponent(name = "web", apiDependencies = setOf("web-api"))
                library(name = "shared", template = common)
                    .createComponent("base")
                    .extendComponent("domain", dependencies = setOf("base"))
                    .extendComponent("db", dependencies = setOf("base"))

                val customer = module(name = "customer", templates = setOf(common, web))
                val order = module(name = "order", templates = setOf(common, web))
                    .createComponent(name = "external-api")
                module(name = "inventory")
                    .createComponent(name = "main")
                bundle("ordering", includes = setOf(customer, order))
                bundle("app", plugin = bundlePlugin.id)
            }

            val modules = moduleRepository.load()

            val domainComponent = component(
                reference = domainComponentRef,
                plugin = domainPlugin,
            )
            val dbComponent = component(
                reference = dbComponentRef,
                plugin = dbPlugin,
                dependsOn = setOf(Dependency(component = domainComponentRef, type = IMPLEMENTATION)),
            )
            val webApiComponent = component(
                reference = webApiComponentRef,
            )
            val webComponent = component(
                reference = webComponentRef,
                dependsOn = setOf(Dependency(component = webApiComponentRef, type = API)),
            )
            val externalApiComponent = component(
                reference = externalApiComponentRef,
            )

            assertThat(modules).containsExactlyInAnyOrder(
                LibraryModule(
                    reference = sharedModuleRef,
                    components = setOf(
                        domainComponent.copy(
                            dependsOn = setOf(Dependency(component = baseComponentRef, type = IMPLEMENTATION))
                        ),
                        dbComponent.copy(
                            dependsOn =
                                setOf(
                                    Dependency(component = domainComponentRef, type = IMPLEMENTATION),
                                    Dependency(component = baseComponentRef, type = IMPLEMENTATION),
                                )
                        ),
                        component(reference = baseComponentRef),
                    ),
                ),
                DomainModule(
                    reference = customerModuleRef,
                    components = setOf(domainComponent, dbComponent, webApiComponent, webComponent),
                    usedLibraries = setOf(sharedModuleRef),
                ),
                DomainModule(
                    reference = orderModuleRef,
                    components = setOf(
                        domainComponent,
                        dbComponent,
                        webApiComponent,
                        webComponent,
                        externalApiComponent
                    ),
                    usedLibraries = setOf(sharedModuleRef),
                ),
                DomainModule(
                    reference = inventoryModuleRef,
                    components = setOf(component(reference = ComponentReference("main"))),
                    usedLibraries = setOf(sharedModuleRef),
                ),
                BundleModule(
                    reference = orderingModuleRef,
                    plugin = null,
                    includes = setOf(customerModuleRef, orderModuleRef)
                ),
                BundleModule(
                    reference = appModuleRef,
                    plugin = bundlePlugin,
                    includes = setOf(sharedModuleRef, customerModuleRef, orderModuleRef, inventoryModuleRef),
                ),
            )
        }

    }

}

private fun ModuleRepository.loadSingleComponent() = loadSingleModule().components.single()

private fun ModuleRepository.loadSingleModule() = load().single() as DomainModule
