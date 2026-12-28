package ch.ergon.arciphant.core

import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Before running this test with IntelliJ, the project should be built using Gradle.
 * See https://jdriven.com/blog/2021/01/gradlerunner-tests-intellij
 */
class ArciphantSettingsPluginTest {

    @TempDir
    private lateinit var projectFolder: File

    private val settingsFile by lazy { projectFolder.resolve("settings.gradle.kts") }
    private val buildFile by lazy { projectFolder.resolve("build.gradle.kts") }

    private val gradleRunner by lazy {
        GradleRunner.create()
            .withProjectDir(projectFolder)
            .withPluginClasspath()
            .forwardOutput()
    }

    @Test
    fun `test that library is created according to configuration`() {
        settingsFileWithArciphant(
            """
            val sampleTemplate = template()
                .createComponent("api")
                .createComponent("domain")
            
            library("test", template = sampleTemplate)
            """
        )
        val result = gradleRunner
            .withArguments("-q", "projects")
            .build()

        assertThat(result.output).contains("Project ':test:api'")
        assertThat(result.output).contains("Project ':test:domain'")
    }

    @Test
    fun `test that module is created according to configuration`() {
        settingsFileWithArciphant(
            """
            val sampleTemplate = template()
                .createComponent("api")
                .createComponent("domain")
            
            module("test", template = sampleTemplate)
            """
        )
        val result = gradleRunner
            .withArguments("-q", "projects")
            .build()

        assertThat(result.output).contains("Project ':test:api'")
        assertThat(result.output).contains("Project ':test:domain'")
    }

    @Test
    fun `test that base paths are applied to module projects`() {
        settingsFileWithArciphant(
            """
            basePath("backend:services")

            val sampleTemplate = template().createComponent("domain")

            module("orders", template = sampleTemplate)
            module("reporting", basePath = "infra/tools", template = sampleTemplate)
            """
        )
        val result = gradleRunner
            .withArguments("-q", "projects")
            .build()

        assertThat(result.output).contains("Project ':backend:services:orders:domain'")
        assertThat(result.output).contains("Project ':infra:tools:reporting:domain'")
        assertThat(result.output).doesNotContain(":backend:services:reporting")
    }

    @Test
    fun `test that component project folders are created in the project layout`() {
        settingsFileWithArciphant(
            """
            module("test")
                .createComponent("domain")
                .createComponent("web")
            """
        )

        gradleRunner.withArguments("-q", "projects").build()

        assertThat(projectFolder.resolve("test/domain")).isDirectory()
        assertThat(projectFolder.resolve("test/web")).isDirectory()
    }

    @Test
    fun `test that project folder creation can be disabled`() {
        settingsFileWithArciphant(
            """
            disableProjectFolderCreation()

            module("test").createComponent("domain")
            """
        )

        // Gradle >= 9 refuses to configure projects whose folder does not exist
        val result = gradleRunner.withArguments("-q", "projects").buildAndFail()

        assertThat(result.output).contains("Configuring project ':test' without an existing directory is not allowed")
        assertThat(projectFolder.resolve("test")).doesNotExist()
    }

    @Test
    fun `test that package structure validation is scoped to the selected project`() {
        settingsFileWithArciphant(
            """
            packageStructureValidation {
                basePackageName("com.example")
            }

            val sampleTemplate = template()
                .createComponent("api")
                .createComponent("domain")

            module("test", template = sampleTemplate)
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("test/api/src/main/java/com/example/test/api/Valid.java").write(
            """
            package com.example.test.api;
            """
        )
        val invalidSourceFile = projectFolder.resolve("test/domain/src/main/java/wrong/Invalid.java")
        invalidSourceFile.write(
            """
            package wrong;
            """
        )

        val validResult = gradleRunner
            .withArguments(":test:api:validatePackageStructure")
            .build()
        assertThat(validResult.task(":test:api:validatePackageStructure")?.outcome)
            .isEqualTo(TaskOutcome.SUCCESS)

        val invalidResult = gradleRunner
            .withArguments("validatePackageStructure")
            .buildAndFail()
        assertThat(invalidResult.task(":test:domain:validatePackageStructure")?.outcome)
            .isEqualTo(TaskOutcome.FAILED)
        assertThat(invalidResult.output)
            .contains("Source file '${invalidSourceFile.path}' has invalid package name.")
    }

    @Test
    fun `test that components can be created as source sets`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("test")
                .createComponent("domain")
                .createComponent("application", apiDependencies = setOf("domain"))
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("test/build.gradle.kts").write(
            """
            dependencies {
                add("applicationTestImplementation", "org.junit.jupiter:junit-jupiter:5.11.3")
                add("applicationTestRuntimeOnly", "org.junit.platform:junit-platform-launcher")
            }
            """
        )
        projectFolder.resolve("test/src/domain/java/example/domain/Domain.java").write(
            """
            package example.domain;

            public class Domain {
                public String value() { return "domain"; }
            }
            """
        )
        projectFolder.resolve("test/src/domainTestFixtures/java/example/domain/DomainFixtures.java").write(
            """
            package example.domain;

            public class DomainFixtures {
                public static Domain create() { return new Domain(); }
            }
            """
        )
        projectFolder.resolve("test/src/application/java/example/application/Application.java").write(
            """
            package example.application;

            import example.domain.Domain;

            public class Application {
                public Domain domain() { return new Domain(); }
            }
            """
        )
        projectFolder.resolve("test/src/applicationTestFixtures/java/example/application/ApplicationFixtures.java")
            .write(
                """
            package example.application;

            import example.domain.DomainFixtures;

            public class ApplicationFixtures {
                public static Application create() {
                    DomainFixtures.create();
                    return new Application();
                }
            }
            """
            )
        projectFolder.resolve("test/src/applicationTest/java/example/application/ApplicationTest.java").write(
            """
            package example.application;

            import org.junit.jupiter.api.Test;

            import static org.junit.jupiter.api.Assertions.assertNotNull;

            class ApplicationTest {
                @Test
                void createsApplication() {
                    assertNotNull(ApplicationFixtures.create());
                }
            }
            """
        )

        val projectsResult = gradleRunner.withArguments("-q", "projects").build()
        val buildResult = gradleRunner.withArguments(":test:build").build()

        assertThat(projectsResult.output).contains("Project ':test'")
        assertThat(projectsResult.output).doesNotContain("Project ':test:domain'")
        assertThat(buildResult.task(":test:domainClasses")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(buildResult.task(":test:applicationClasses")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(buildResult.task(":test:applicationTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Test
    fun `test that library source sets are consumed by modules`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            val template = template().createComponent("api")
            library("shared", template = template)
            module("module", template = template)
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("module/build.gradle.kts").write(
            """
            dependencies {
                add("apiTestImplementation", "org.junit.jupiter:junit-jupiter:5.11.3")
                add("apiTestRuntimeOnly", "org.junit.platform:junit-platform-launcher")
            }
            """
        )
        projectFolder.resolve("shared/src/api/java/example/shared/SharedApi.java").write(
            """
            package example.shared;

            public class SharedApi {}
            """
        )
        projectFolder.resolve("shared/src/apiTestFixtures/java/example/shared/SharedFixtures.java").write(
            """
            package example.shared;

            public class SharedFixtures {
                public static SharedApi create() { return new SharedApi(); }
            }
            """
        )
        projectFolder.resolve("module/src/api/java/example/module/ModuleApi.java").write(
            """
            package example.module;

            import example.shared.SharedApi;

            public class ModuleApi extends SharedApi {}
            """
        )
        projectFolder.resolve("module/src/apiTestFixtures/java/example/module/ModuleFixtures.java").write(
            """
            package example.module;

            import example.shared.SharedFixtures;

            public class ModuleFixtures {
                public static ModuleApi create() {
                    SharedFixtures.create();
                    return new ModuleApi();
                }
            }
            """
        )
        projectFolder.resolve("module/src/apiTest/java/example/module/ModuleApiTest.java").write(
            """
            package example.module;

            import org.junit.jupiter.api.Test;

            import static org.junit.jupiter.api.Assertions.assertNotNull;

            class ModuleApiTest {
                @Test
                void createsModuleApi() {
                    assertNotNull(ModuleFixtures.create());
                }
            }
            """
        )

        val result = gradleRunner.withArguments(":module:test").build()

        assertThat(result.task(":shared:compileApiJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":shared:compileApiTestFixturesJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":module:apiTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Test
    fun `test that source set names and flags can be overridden`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()
            withTestSourceSet(false)
            withTestFixturesSourceSet(false)
            testSourceSetName { "${'$'}{it}Spec" }
            testFixturesSourceSetName { "${'$'}{it}Fixtures" }

            module("test").createComponent(
                name = "domain",
                withTestSourceSet = true,
                withTestFixturesSourceSet = true,
            )
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("test/build.gradle.kts").write(
            """
            dependencies {
                add("domainSpecImplementation", "org.junit.jupiter:junit-jupiter:5.11.3")
                add("domainSpecRuntimeOnly", "org.junit.platform:junit-platform-launcher")
            }
            """
        )
        projectFolder.resolve("test/src/domain/java/example/Domain.java").write(
            """
            package example;

            public class Domain {}
            """
        )
        projectFolder.resolve("test/src/domainFixtures/java/example/DomainFixtures.java").write(
            """
            package example;

            public class DomainFixtures {
                public static Domain create() { return new Domain(); }
            }
            """
        )
        projectFolder.resolve("test/src/domainSpec/java/example/DomainSpec.java").write(
            """
            package example;

            import org.junit.jupiter.api.Test;

            import static org.junit.jupiter.api.Assertions.assertNotNull;

            class DomainSpec {
                @Test
                void createsDomain() {
                    assertNotNull(DomainFixtures.create());
                }
            }
            """
        )

        val result = gradleRunner.withArguments(":test:test").build()

        assertThat(result.task(":test:domainSpec")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":test:compileDomainFixturesJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Test
    fun `test that components of other modules can be used through project DSL`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("producer").createComponent("api", exposed = true)
            module("consumer").createComponent("application")
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("consumer/build.gradle.kts").write(
            """
            dependencies {
                "applicationImplementation"(arciphant.component(module = "producer", component = "api"))
            }
            """
        )
        projectFolder.resolve("producer/src/api/java/example/producer/Api.java").write(
            """
            package example.producer;

            public class Api {}
            """
        )
        projectFolder.resolve("producer/src/apiTestFixtures/java/example/producer/ApiFixtures.java").write(
            """
            package example.producer;

            public class ApiFixtures {
                public static Api create() { return new Api(); }
            }
            """
        )
        projectFolder.resolve("consumer/src/application/java/example/consumer/Application.java").write(
            """
            package example.consumer;

            import example.producer.Api;

            public class Application extends Api {}
            """
        )
        projectFolder.resolve("consumer/src/applicationTestFixtures/java/example/consumer/ApplicationFixtures.java")
            .write(
                """
            package example.consumer;

            import example.producer.ApiFixtures;

            public class ApplicationFixtures {
                public static Application create() {
                    ApiFixtures.create();
                    return new Application();
                }
            }
            """
            )

        val result = gradleRunner.withArguments(":consumer:compileApplicationTestFixturesJava").build()

        assertThat(result.task(":producer:compileApiJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":producer:compileApiTestFixturesJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":consumer:compileApplicationTestFixturesJava")?.outcome)
            .isEqualTo(TaskOutcome.SUCCESS)
    }

    @Nested
    inner class ProjectsWithoutComponentsTest {

        @Test
        fun `it should let unmanaged projects depend on components in the source set layout`() {
            settingsFileWithArciphant(
                """
                sourceSetComponentLayout()

                module("producer")
                    .createComponent("model")
                    .createComponent("api", dependencies = setOf("model"))
                """
            )
            settingsFile.appendText("\ninclude(\"e2e\")\n")
            buildFileWithJvmPlugins()
            projectFolder.resolve("e2e/build.gradle.kts").write(
                """
                dependencies {
                    "testImplementation"(arciphant.component(module = "producer", component = "api"))
                    "testImplementation"("org.junit.jupiter:junit-jupiter:5.11.3")
                    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
                }
                """
            )
            projectFolder.resolve("producer/src/model/java/example/producer/Model.java").write(
                """
                package example.producer;

                public class Model {}
                """
            )
            projectFolder.resolve("producer/src/api/java/example/producer/Api.java").write(
                """
                package example.producer;

                public class Api {
                    public Object create() { return new Model(); }
                }
                """
            )
            projectFolder.resolve("e2e/src/test/java/example/e2e/ApiTest.java").write(
                """
                package example.e2e;

                import example.producer.Api;
                import org.junit.jupiter.api.Test;

                import static org.junit.jupiter.api.Assertions.assertNotNull;

                class ApiTest {
                    @Test
                    void createsModel() {
                        // needs the 'model' component at runtime, which only the runtime leg provides
                        assertNotNull(new Api().create());
                    }
                }
                """
            )

            val result = gradleRunner.withArguments(":e2e:test").build()

            assertThat(result.task(":e2e:test")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should let bundle projects depend on components in the source set layout`() {
            settingsFileWithArciphant(
                """
                sourceSetComponentLayout()

                module("producer")
                    .createComponent("model")
                    .createComponent("api", dependencies = setOf("model"))
                // the bundle does not include the producer module, so the component dependency is its only access
                val other = module("other")
                other.createComponent("api")
                bundle("application", includes = setOf(other))
                """
            )
            buildFileWithJvmPlugins()
            projectFolder.resolve("application/build.gradle.kts").write(
                """
                dependencies {
                    "implementation"(arciphant.component(module = "producer", component = "api"))
                    "testImplementation"("org.junit.jupiter:junit-jupiter:5.11.3")
                    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
                }
                """
            )
            projectFolder.resolve("producer/src/model/java/example/producer/Model.java").write(
                """
                package example.producer;

                public class Model {}
                """
            )
            projectFolder.resolve("producer/src/api/java/example/producer/Api.java").write(
                """
                package example.producer;

                public class Api {
                    public Object create() { return new Model(); }
                }
                """
            )
            projectFolder.resolve("application/src/test/java/example/application/ApiTest.java").write(
                """
                package example.application;

                import example.producer.Api;
                import org.junit.jupiter.api.Test;

                import static org.junit.jupiter.api.Assertions.assertNotNull;

                class ApiTest {
                    @Test
                    void createsModel() {
                        // needs the 'model' component at runtime, which only the runtime leg provides
                        assertNotNull(new Api().create());
                    }
                }
                """
            )

            val result = gradleRunner.withArguments(":application:test").build()

            assertThat(result.task(":application:test")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should let unmanaged projects depend on components in the project layout`() {
            settingsFileWithArciphant(
                """
                module("producer").createComponent("api", exposed = true)
                """
            )
            settingsFile.appendText("\ninclude(\"e2e\")\n")
            buildFileWithJvmPlugins()
            projectFolder.resolve("e2e/build.gradle.kts").write(
                """
                dependencies {
                    "implementation"(arciphant.component(":producer:api"))
                }
                """
            )
            projectFolder.resolve("producer/api/src/main/java/example/producer/Api.java").write(
                """
                package example.producer;

                public class Api {}
                """
            )
            projectFolder.resolve("e2e/src/main/java/example/e2e/Client.java").write(
                """
                package example.e2e;

                public class Client extends example.producer.Api {}
                """
            )

            val result = gradleRunner.withArguments(":e2e:compileJava").build()

            assertThat(result.task(":e2e:compileJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }
    }

    @Test
    fun `test that bundles consume source set modules`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("module").createComponent("api")
            bundle("application")
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("module/src/api/java/example/module/Api.java").write(
            """
            package example.module;

            public class Api {}
            """
        )
        projectFolder.resolve("application/src/main/java/example/application/Application.java").write(
            """
            package example.application;

            import example.module.Api;

            public class Application extends Api {}
            """
        )

        val result = gradleRunner.withArguments(":application:compileJava").build()

        assertThat(result.task(":module:compileApiJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":module:jar")).isNull()
        assertThat(result.task(":module:apiComponentJar")).isNull()
        assertThat(result.task(":application:compileJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Nested
    inner class BundleTestFixturesTest {

        @Test
        fun `it should give the bundle tests access to the test fixtures of source set modules`() {
            settingsFileWithArciphant(
                """
                sourceSetComponentLayout()

                module("module")
                    .createComponent("api")
                    .createComponent("domain", withTestFixturesSourceSet = false)
                bundle("application")
                """
            )
            buildFileWithJvmPlugins()
            writeModuleSources(apiFolder = "module/src/api", apiFixturesFolder = "module/src/apiTestFixtures")
            writeBundleTest()

            val result = gradleRunner.withArguments(":application:test").build()

            assertThat(result.task(":module:compileApiTestFixturesJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":application:test")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should give the bundle tests access to the test fixtures of component projects`() {
            settingsFileWithArciphant(
                """
                module("module")
                    .createComponent("api")
                    .createComponent("domain")
                bundle("application")
                """
            )
            // only the 'api' component has test fixtures, and the bundle itself has none
            buildFileWithJvmPlugins()
            projectFolder.resolve("module/api/build.gradle.kts").write(
                """
                plugins { `java-test-fixtures` }
                """
            )
            writeModuleSources(apiFolder = "module/api/src/main", apiFixturesFolder = "module/api/src/testFixtures")
            writeBundleTest()

            val result = gradleRunner.withArguments(":application:test").build()

            assertThat(result.task(":module:api:compileTestFixturesJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":application:test")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should not put the test fixtures on the runtime classpath of the bundle`() {
            settingsFileWithArciphant(
                """
                module("module").createComponent("api")
                bundle("application")
                """
            )
            buildFileWithJvmPlugins()
            projectFolder.resolve("module/api/build.gradle.kts").write(
                """
                plugins { `java-test-fixtures` }
                """
            )

            val result = gradleRunner
                .withArguments("-q", ":application:dependencies", "--configuration", "runtimeClasspath")
                .build()

            assertThat(result.output).contains("project ':module:api'")
            assertThat(result.output).doesNotContain("test-fixtures")
        }

        private fun writeModuleSources(apiFolder: String, apiFixturesFolder: String) {
            projectFolder.resolve("$apiFolder/java/example/module/Api.java").write(
                """
                package example.module;

                public class Api {}
                """
            )
            projectFolder.resolve("$apiFixturesFolder/java/example/module/ApiFixtures.java").write(
                """
                package example.module;

                public class ApiFixtures {
                    public static Api create() { return new Api(); }
                }
                """
            )
        }

        private fun writeBundleTest() {
            projectFolder.resolve("application/build.gradle.kts").write(
                """
                dependencies {
                    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
                    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
                }
                """
            )
            projectFolder.resolve("application/src/test/java/example/application/ApplicationTest.java").write(
                """
                package example.application;

                import example.module.ApiFixtures;
                import org.junit.jupiter.api.Test;

                import static org.junit.jupiter.api.Assertions.assertNotNull;

                class ApplicationTest {
                    @Test
                    void usesModuleFixtures() {
                        assertNotNull(ApiFixtures.create());
                    }
                }
                """
            )
        }
    }

    @Nested
    inner class SourceSetLayoutClasspaths {

        @BeforeEach
        fun setUp() {
            settingsFileWithArciphant(
                """
                sourceSetComponentLayout()

                val sampleTemplate = template()
                    .createComponent("api")
                    .createComponent("domain", dependencies = setOf("api"))

                module("module", template = sampleTemplate)
                bundle("application")
                """
            )
            buildFileWithJvmPlugins(
                """
                ${printFilesTask(project = ":application", configuration = "runtimeClasspath")}
                ${printFilesTask(project = ":application", configuration = "runtimeClasspathJars")}
                ${printFilesTask(project = ":module", configuration = "domainTestRuntimeClasspath")}
                """
            )
        }

        @Test
        fun `it should put the output directories of source set modules on the runtime classpath of bundles`() {
            val result = gradleRunner.withArguments(":application:printRuntimeClasspath").build()

            assertThat(result.printedFiles()).containsExactlyInAnyOrder(
                "module/build/classes/java/api",
                "module/build/resources/api",
                "module/build/classes/java/domain",
                "module/build/resources/domain",
            )
            assertThat(result.task(":module:apiComponentJar")).isNull()
            assertThat(result.task(":module:domainComponentJar")).isNull()
        }

        @Test
        fun `it should put the jars of source set modules on the runtimeClasspathJars configuration of bundles`() {
            val result = gradleRunner.withArguments(":application:printRuntimeClasspathJars").build()

            assertThat(result.printedFiles()).containsExactlyInAnyOrder(
                "module/build/libs/module-api.jar",
                "module/build/libs/module-domain.jar",
            )
            assertThat(result.task(":module:apiComponentJar")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":module:domainComponentJar")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should keep the output directories of other component source sets on their runtime classpath`() {
            val result = gradleRunner.withArguments(":module:printDomainTestRuntimeClasspath").build()

            // a jar next to the directories would put every class and resource twice on the classpath
            assertThat(result.printedFiles()).noneMatch { it.endsWith(".jar") }
            assertThat(result.printedFiles()).contains(
                "module/build/classes/java/domain",
                "module/build/resources/domain",
                "module/build/classes/java/api",
                "module/build/resources/api",
            )
        }

        @Test
        fun `it should not build jars of component source sets when assembling`() {
            val result = gradleRunner.withArguments("assemble").build()

            assertThat(result.task(":module:apiComponentJar")).isNull()
            assertThat(result.task(":module:domainComponentJar")).isNull()
        }

        /**
         * Prints the files of the given configuration. The configuration is an input of the task, so that the tasks
         * building its files run before.
         */
        private fun printFilesTask(project: String, configuration: String) =
            """
            project("$project") {
                tasks.register("print${configuration.replaceFirstChar { it.uppercase() }}") {
                    val files = configurations.named("$configuration")
                    inputs.files(files)
                    val root = rootDir
                    doLast {
                        files.get().files.forEach { println("FILE " + it.relativeTo(root).invariantSeparatorsPath) }
                    }
                }
            }
            """

        private fun BuildResult.printedFiles() =
            output.lines().filter { it.startsWith("FILE ") }.map { it.removePrefix("FILE ") }
    }

    @Test
    fun `test that Kotlin component source sets are associated`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("module")
                .createComponent("domain")
                .createComponent("application", dependencies = setOf("domain"))
            """
        )
        buildFile.write(
            """
            plugins {
                kotlin("jvm") version "2.4.21" apply false
            }

            allprojects {
                pluginManager.apply("org.jetbrains.kotlin.jvm")
                pluginManager.apply("java-library")
                repositories { mavenCentral() }
            }
            """
        )
        projectFolder.resolve("module/src/domain/kotlin/example/domain/Domain.kt").write(
            """
            package example.domain

            internal class Domain
            """
        )
        projectFolder.resolve("module/src/domainTestFixtures/kotlin/example/domain/DomainFixtures.kt").write(
            """
            package example.domain

            fun createDomain(): Any = Domain()
            """
        )
        projectFolder.resolve("module/src/application/kotlin/example/application/Application.kt").write(
            """
            package example.application

            class Application
            """
        )
        projectFolder.resolve("module/src/applicationTestFixtures/kotlin/example/application/ApplicationFixtures.kt")
            .write(
                """
            package example.application

            import example.domain.createDomain

            fun createApplication(): Application {
                createDomain()
                return Application()
            }
            """
            )

        val result = gradleRunner.withArguments(":module:compileApplicationTestFixturesKotlin").build()

        assertThat(result.task(":module:compileDomainKotlin")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":module:compileDomainTestFixturesKotlin")?.outcome)
            .isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":module:compileApplicationTestFixturesKotlin")?.outcome)
            .isEqualTo(TaskOutcome.SUCCESS)
        // Kotlin adds a task named '<compilation>Jar' to associated compilations, the component jars must not match it
        assertThat(result.tasks.map { it.path }).noneMatch { it.endsWith("Jar") }
    }

    @Nested
    inner class FriendDependenciesTest {

        private fun setUpFriendProject(dependencyParameter: String) {
            settingsFileWithArciphant(
                """
                sourceSetComponentLayout()

                module("module")
                    .createComponent("domain")
                    .createComponent("application", $dependencyParameter = setOf("domain"))
                """
            )
            buildFile.write(
                """
                plugins {
                    kotlin("jvm") version "2.4.21" apply false
                }

                allprojects {
                    pluginManager.apply("org.jetbrains.kotlin.jvm")
                    pluginManager.apply("java-library")
                    repositories { mavenCentral() }
                }
                """
            )
            projectFolder.resolve("module/src/domain/kotlin/example/domain/Domain.kt").write(
                """
                package example.domain

                internal class Domain
                """
            )
            projectFolder.resolve("module/src/domainTestFixtures/kotlin/example/domain/DomainFixtures.kt").write(
                """
                package example.domain

                internal fun createDomain() = Domain()
                """
            )
            projectFolder.resolve("module/src/application/kotlin/example/application/Application.kt").write(
                """
                package example.application

                import example.domain.Domain

                class Application {
                    internal val domain = Domain()
                }
                """
            )
            projectFolder.resolve("module/src/applicationTestFixtures/kotlin/example/application/ApplicationFixtures.kt")
                .write(
                    """
                    package example.application

                    import example.domain.createDomain

                    internal fun createApplicationDomain() = createDomain()
                    """
                )
            projectFolder.resolve("module/src/applicationTest/kotlin/example/application/ApplicationTest.kt").write(
                """
                package example.application

                import example.domain.Domain

                class ApplicationTest {
                    internal fun domain(): Domain = createApplicationDomain()
                }
                """
            )
        }

        @Test
        fun `it should give access to internal declarations of friend components`() {
            setUpFriendProject("friendDependencies")

            val result = gradleRunner.withArguments(":module:compileApplicationTestKotlin").build()

            assertThat(result.task(":module:compileApplicationKotlin")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":module:compileApplicationTestFixturesKotlin")?.outcome)
                .isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":module:compileApplicationTestKotlin")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should not give access to internal declarations of regular dependencies`() {
            setUpFriendProject("dependencies")

            val result = gradleRunner.withArguments(":module:compileApplicationKotlin").buildAndFail()

            assertThat(result.task(":module:compileApplicationKotlin")?.outcome).isEqualTo(TaskOutcome.FAILED)
            assertThat(result.output).contains("Cannot access 'class Domain : Any': it is internal")
        }

        @Test
        fun `it should add friend paths of friend components for IntelliJ builds`() {
            setUpFriendProject("friendDependencies")
            projectFolder.resolve("module/build.gradle.kts").write(
                """
                tasks.register("printFreeCompilerArgs") {
                    val args = provider {
                        listOf("compileApplicationKotlin", "compileApplicationTestKotlin").associateWith {
                            (tasks.getByName(it) as org.jetbrains.kotlin.gradle.tasks.KotlinCompile)
                                .compilerOptions.freeCompilerArgs.get()
                        }
                    }
                    doLast { args.get().forEach { (task, args) -> println("${'$'}task: ${'$'}args") } }
                }
                """
            )

            val result = gradleRunner.withArguments(":module:printFreeCompilerArgs", "-Didea.sync.active=true").build()

            val moduleFolder = projectFolder.resolve("module").canonicalPath
            val applicationArgs = result.output.lines().single { it.startsWith("compileApplicationKotlin: ") }
            assertThat(applicationArgs).contains("-Xfriend-paths=").contains("$moduleFolder/out/domain/classes")
            val testArgs = result.output.lines().single { it.startsWith("compileApplicationTestKotlin: ") }
            assertThat(testArgs).contains(
                "$moduleFolder/out/applicationTestFixtures/classes",
                "$moduleFolder/out/application/classes",
                "$moduleFolder/out/domain/classes",
            )
        }
    }

    @Test
    fun `test that default Kotlin compile tasks compile the component source sets`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("module").createComponent("domain")
            """
        )
        buildFile.write(
            """
            plugins {
                kotlin("jvm") version "2.4.21" apply false
            }

            allprojects {
                pluginManager.apply("org.jetbrains.kotlin.jvm")
                pluginManager.apply("java-library")
                repositories { mavenCentral() }
            }
            """
        )
        projectFolder.resolve("module/src/domain/kotlin/example/domain/Domain.kt").write(
            """
            package example.domain

            class Domain
            """
        )
        projectFolder.resolve("module/src/domainTest/kotlin/example/domain/DomainTest.kt").write(
            """
            package example.domain

            class DomainTest {
                fun createsDomain(): Domain = Domain()
            }
            """
        )

        val mainResult = gradleRunner.withArguments(":module:compileKotlin").build()
        val testResult = gradleRunner.withArguments(":module:compileTestKotlin").build()

        assertThat(mainResult.task(":module:compileDomainKotlin")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(testResult.task(":module:compileDomainTestKotlin")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(testResult.task(":module:compileDomainTestFixturesKotlin")?.outcome)
            .isEqualTo(TaskOutcome.NO_SOURCE)
    }

    @Test
    fun `test that component source sets cannot be customized in a bundle project`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("test").createComponent("domain")
            bundle("application")
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("application/build.gradle.kts").write(
            """
            arciphant.customizeAllComponents { }
            """
        )

        val result = gradleRunner.withArguments(":application:help").buildAndFail()

        assertThat(result.output).contains("Unresolved reference 'customizeAllComponents'")
    }

    @Test
    fun `test that component source sets can be customized`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("test").createComponent("domain")
            """
        )
        buildFileWithJvmPlugins()
        projectFolder.resolve("test/build.gradle.kts").write(
            """
            arciphant.customizeAllComponents {
                productionSourceSet { sourceSet, componentName ->
                    sourceSet.java.setSrcDirs(listOf("${'$'}componentName/java"))
                    sourceSet.resources.setSrcDirs(listOf("${'$'}componentName/resources"))
                }
            }
            arciphant.customizeComponent("domain") {
                testSourceSet { sourceSet ->
                    sourceSet.java.setSrcDirs(listOf("${'$'}componentName/test/java"))
                }
            }

            dependencies {
                add("domainTestImplementation", "org.junit.jupiter:junit-jupiter:5.11.3")
                add("domainTestRuntimeOnly", "org.junit.platform:junit-platform-launcher")
            }
            """
        )
        projectFolder.resolve("test/domain/java/example/Domain.java").write(
            """
            package example;

            public class Domain {}
            """
        )
        projectFolder.resolve("test/domain/test/java/example/DomainTest.java").write(
            """
            package example;

            import org.junit.jupiter.api.Test;

            import static org.junit.jupiter.api.Assertions.assertNotNull;

            class DomainTest {
                @Test
                void createsDomain() {
                    assertNotNull(new Domain());
                }
            }
            """
        )

        val result = gradleRunner.withArguments(":test:test").build()

        assertThat(result.task(":test:compileDomainJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":test:domainTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Test
    fun `test that only the module project folder is created in the source set layout`() {
        settingsFileWithArciphant(
            """
            sourceSetComponentLayout()

            module("test")
                .createComponent("domain")
                .createComponent("application")
            """
        )
        buildFileWithJvmPlugins()

        gradleRunner.withArguments("-q", "projects").build()

        // the module project folder is required by Gradle, the source set folders are not:
        // their location may be customized, so Arciphant must not create the default 'src/<sourceSet>' folders
        assertThat(projectFolder.resolve("test")).isDirectory()
        assertThat(projectFolder.resolve("test/src")).doesNotExist()
    }

    @Nested
    inner class UsedLibrariesTest {

        @Nested
        inner class SourceSetLayout {

            @Test
            fun `it should compile against a library that a module chooses and against the libraries of that library`() {
                verifyChosenLibraries("sourceSetComponentLayout()") { module -> "$module/src/api/java" }
            }
        }

        @Nested
        inner class ProjectLayout {

            @Test
            fun `it should compile against a library that a module chooses and against the libraries of that library`() {
                verifyChosenLibraries("") { module -> "$module/api/src/main/java" }
            }
        }

        private fun verifyChosenLibraries(layout: String, sourceFolder: (String) -> String) {
            settingsFileWithArciphant(
                """
                $layout
                val template = template().createComponent("api")
                val a = library("a", template = template, optIn = true)
                val b = library("b", template = template, optIn = true).usesLibraries(a)
                module("m", template = template).usesLibraries(b)
                module("n", template = template)
                """
            )
            // javac translates its messages into the language of the machine
            buildFileWithJvmPlugins(
                """
                allprojects {
                    tasks.withType<JavaCompile>().configureEach {
                        options.isFork = true
                        options.forkOptions.jvmArgs = listOf("-Duser.language=en")
                    }
                }
                """
            )
            projectFolder.resolve("${sourceFolder("a")}/example/a/AApi.java").write(
                """
                package example.a;

                public class AApi {}
                """
            )
            fun writeClassUsingLibrary(module: String) =
                projectFolder.resolve("${sourceFolder(module)}/example/$module/UsesA.java").write(
                    """
                    package example.$module;

                    import example.a.AApi;

                    public class UsesA extends AApi {}
                    """
                )
            writeClassUsingLibrary("m")

            gradleRunner.withArguments("build").build()

            writeClassUsingLibrary("n")
            val result = gradleRunner.withArguments("build").buildAndFail()

            assertThat(result.output).contains("package example.a does not exist")
        }
    }

    @Nested
    inner class ProjectDirTest {

        private val rootFolder by lazy { projectFolder.resolve("root") }
        private val outsideFolder by lazy { projectFolder.resolve("outside/orders") }

        @Test
        fun `it should place a module in its project directory in the source set layout`() {
            projectWithArciphant(
                """
                sourceSetComponentLayout()

                module("orders", projectDir = "services/orders").createComponent("domain")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":orders=services/orders")
            assertThat(rootFolder.resolve("services/orders")).isDirectory()
            assertThat(rootFolder.resolve("orders")).doesNotExist()
        }

        @Test
        fun `it should place component projects below the project directory in the project layout`() {
            projectWithArciphant(
                """
                module("orders", projectDir = "services/orders").createComponent("domain")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":orders=services/orders", ":orders:domain=services/orders/domain")
            assertThat(rootFolder.resolve("services/orders/domain")).isDirectory()
            assertThat(rootFolder.resolve("orders")).doesNotExist()
        }

        @Test
        fun `it should create the folders of the base path of a module with a project directory`() {
            projectWithArciphant(
                """
                module("orders", basePath = "backend", projectDir = "services/orders").createComponent("domain")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":backend=backend", ":backend:orders:domain=services/orders/domain")
        }

        @Test
        fun `it should place a bundle in its project directory`() {
            projectWithArciphant(
                """
                bundle("app", projectDir = "apps/app")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":app=apps/app")
        }

        @Test
        fun `it should use an existing project directory outside the root directory`() {
            outsideFolder.mkdirs()
            projectWithArciphant(
                """
                sourceSetComponentLayout()

                module("orders", projectDir = "../outside/orders").createComponent("domain")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":orders=../outside/orders")
        }

        @Test
        fun `it should place component projects below a project directory outside the root directory`() {
            outsideFolder.resolve("domain").mkdirs()
            projectWithArciphant(
                """
                module("orders", projectDir = "../outside/orders").createComponent("domain")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":orders=../outside/orders", ":orders:domain=../outside/orders/domain")
            assertThat(rootFolder.resolve("orders")).doesNotExist()
        }

        @Test
        fun `it should take an absolute project directory as it is`() {
            val absoluteFolder = outsideFolder.canonicalFile
            absoluteFolder.mkdirs()
            projectWithArciphant(
                """
                sourceSetComponentLayout()

                module("orders", projectDir = "${absoluteFolder.invariantSeparatorsPath}").createComponent("domain")
                """
            )

            val result = printDirs().build()

            assertThat(result.output.lines()).contains(":orders=../outside/orders")
        }

        @Test
        fun `it should reject two projects with the same directory before it creates folders`() {
            projectWithArciphant(
                """
                module("orders").createComponent("domain")
                module("billing", projectDir = "orders/domain").createComponent("domain")
                """
            )

            val result = printDirs().buildAndFail()

            assertThat(result.output).contains("Projects ':orders:domain' and ':billing' have the same project directory 'orders/domain'.")
            assertThat(rootFolder.resolve("orders")).doesNotExist()
        }

        @Test
        fun `it should reject a missing project directory outside the root directory`() {
            projectWithArciphant(
                """
                sourceSetComponentLayout()

                module("orders", projectDir = "../outside/orders").createComponent("domain")
                """
            )

            val result = printDirs().buildAndFail()

            assertThat(result.output).contains("Project directory '../outside/orders' of module 'orders' does not exist. Arciphant only creates project directories inside the root project directory.")
            assertThat(outsideFolder).doesNotExist()
        }

        @Test
        fun `it should not create a missing component folder outside the root directory`() {
            outsideFolder.mkdirs()
            projectWithArciphant(
                """
                disableProjectFolderCreation()

                module("orders", projectDir = "../outside/orders").createComponent("domain")
                """
            )

            val result = printDirs().buildAndFail()

            assertThat(result.output).contains("Project directory '../outside/orders/domain' of module 'orders' does not exist.")
            assertThat(outsideFolder.resolve("domain")).doesNotExist()
        }

        private fun projectWithArciphant(arciphantConfiguration: String) {
            rootFolder.resolve("settings.gradle.kts").write(
                """
                plugins {
                    id("ch.ergon.arciphant")
                }

                arciphant {
                    $arciphantConfiguration
                }
                """
            )
            rootFolder.resolve("build.gradle.kts").write(
                """
                allprojects {
                    pluginManager.apply("java-library")
                }

                tasks.register("printDirs") {
                    val dirs = subprojects.map { "${'$'}{it.path}=${'$'}{it.projectDir.relativeTo(rootDir).invariantSeparatorsPath}" }
                    doLast { dirs.forEach { println(it) } }
                }
                """
            )
        }

        private fun printDirs() = gradleRunner.withProjectDir(rootFolder).withArguments("-q", "printDirs")
    }

    private fun settingsFileWithArciphant(arciphantConfiguration: String) = settingsFile.write(
        """
                plugins {
                    id("ch.ergon.arciphant")
                }
                
                arciphant {
                    $arciphantConfiguration
                }
                """
    )

    private fun buildFileWithJvmPlugins(additionalConfiguration: String = "") = buildFile.write(
        """
        import org.gradle.api.tasks.testing.Test

        allprojects {
            pluginManager.apply("java-library")
            repositories { mavenCentral() }
            tasks.withType<Test>().configureEach { useJUnitPlatform() }
        }

        $additionalConfiguration
        """
    )

    private fun File.write(content: String) {
        parentFile.mkdirs()
        writeText(content.trimIndent())
    }
}
