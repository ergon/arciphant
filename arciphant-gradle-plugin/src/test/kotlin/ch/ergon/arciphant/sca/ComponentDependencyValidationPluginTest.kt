package ch.ergon.arciphant.sca

import groovy.json.JsonSlurper
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Functional test for the 'validateComponentDependencies' task in both component layouts.
 *
 * Before running this test with IntelliJ, the project should be built using Gradle.
 * See https://jdriven.com/blog/2021/01/gradlerunner-tests-intellij
 */
class ComponentDependencyValidationPluginTest {

    @TempDir
    private lateinit var tempFolder: File

    private val projectFolder by lazy { tempFolder.resolve("root").also { it.mkdirs() } }

    private val gradleRunner by lazy {
        GradleRunner.create()
            .withProjectDir(projectFolder)
            .withPluginClasspath()
            .forwardOutput()
    }

    private val paymentReportFolder by lazy { projectFolder.resolve("payment/build/reports/arciphant") }

    @Nested
    inner class SourceSetLayout {

        @Test
        fun `it should pass when no hidden component is used`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(arciphant.component("ledger:api"))""")

            val result = validate().build()

            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(paymentReportFolder.readSarifResults()).isEmpty()
            assertThat(paymentReportFolder.readCodeQualityIssues()).isEmpty()
        }

        @Test
        fun `it should accept the wiring to a hidden component of a used library`() {
            arciphantBuild(
                """
                sourceSetComponentLayout()
                $MODULE_USING_LIBRARY
                """
            )
            writeClassUsingLibrary { module -> "$module/src/persistence/java" }

            val result = gradleRunner.withArguments("validateComponentDependencies", ":payment:compilePersistenceJava").build()

            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":payment:compilePersistenceJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should report a raw project dependency on a hidden component`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(project(":ledger", "persistenceApiElements"))""")

            val result = validate().buildAndFail()

            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.FAILED)
            assertThat(result.output).contains(PERSISTENCE_VIOLATION)
            val violation = paymentReportFolder.readSarifResults().single()
            assertThat(violation["ruleId"]).isEqualTo("HiddenComponentDependency")
            assertThat(violation.uri()).isEqualTo("payment/build.gradle.kts")
        }

        @Test
        fun `it should report a dependency on the runtime elements of a hidden component`() {
            sourceSetLayoutBuild(""""persistenceRuntimeOnly"(project(":ledger", "persistenceRuntimeElements"))""")

            val result = validate().buildAndFail()

            assertThat(result.output).contains(PERSISTENCE_VIOLATION)
        }

        @Test
        fun `it should report a compile only dependency on a hidden component`() {
            sourceSetLayoutBuild(""""persistenceCompileOnly"(project(":ledger", "persistenceApiElements"))""")

            val result = validate().buildAndFail()

            assertThat(result.output).contains(PERSISTENCE_VIOLATION)
        }

        @Test
        fun `it should report a lazily added dependency on a hidden component`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(provider { project(":ledger", "persistenceApiElements") })""")

            val result = validate().buildAndFail()

            assertThat(result.output).contains(PERSISTENCE_VIOLATION)
        }

        @Test
        fun `it should report a dependency in a shared configuration`() {
            sourceSetLayoutBuild("""implementation(project(":ledger", "persistenceApiElements"))""")

            val result = validate().buildAndFail()

            assertThat(result.output.lines().map { it.trim() })
                .contains("module 'payment' must not depend on component 'persistence' of module 'ledger', because that component is not exposed.")
        }

        @Test
        fun `it should report a component whose configuration names differ from its name`() {
            sourceSetLayoutBuild(
                """"webApiImplementation"(project(":ledger", "persistenceApiElements"))""",
                """module("payment", template = layers).createComponent("web-api")""",
            )

            val result = validate().buildAndFail()

            assertThat(result.output).contains("component 'web-api' of module 'payment' must not depend on component 'persistence' of module 'ledger'")
        }

        @Test
        fun `it should ignore a test dependency on a hidden component`() {
            sourceSetLayoutBuild(""""persistenceTestImplementation"(project(":ledger", "persistenceApiElements"))""")

            val result = validate().build()

            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should ignore a test fixtures dependency on a hidden component`() {
            sourceSetLayoutBuild(""""persistenceTestFixturesImplementation"(project(":ledger", "persistenceApiElements"))""")

            val result = validate().build()

            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should ignore a bundle`() {
            sourceSetLayoutBuild(
                "",
                """module("payment", template = layers)""",
                """bundle("app")""",
            )

            val result = gradleRunner.withArguments(":app:validateComponentDependencies").build()

            assertThat(result.task(":app:validateComponentDependencies")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should ignore a target that is no component`() {
            sourceSetLayoutBuild("""implementation(project(":plain"))""")
            projectFolder.resolve("settings.gradle.kts").appendText("\ninclude(\":plain\")\n")
            projectFolder.resolve("plain").mkdirs()

            val result = validate().build()

            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }
    }

    @Nested
    inner class ProjectLayout {

        @Test
        fun `it should accept the wiring to a hidden component of a used library`() {
            arciphantBuild(MODULE_USING_LIBRARY)
            writeClassUsingLibrary { module -> "$module/persistence/src/main/java" }

            val result = gradleRunner.withArguments("validateComponentDependencies", ":payment:persistence:compileJava").build()

            assertThat(result.task(":payment:persistence:validateComponentDependencies")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.task(":payment:persistence:compileJava")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }

        @Test
        fun `it should report a dependency on a hidden component project in the project layout`() {
            arciphantBuild(
                """
                $LAYERS
                module("payment", template = layers)
                module("ledger", template = layers)
                """
            )
            projectFolder.resolve("payment/persistence/build.gradle.kts")
                .write("""dependencies { "implementation"(project(":ledger:persistence")) }""")

            val result = validate().buildAndFail()

            assertThat(result.task(":payment:persistence:validateComponentDependencies")?.outcome).isEqualTo(TaskOutcome.FAILED)
            assertThat(result.output).contains(PERSISTENCE_VIOLATION)
        }
    }

    @Nested
    inner class Reports {

        private val rootReportFolder by lazy { projectFolder.resolve("build/reports/arciphant") }

        @Test
        fun `it should validate all projects from the root project`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(project(":ledger", "persistenceApiElements"))""")

            val result = validate().buildAndFail()

            assertThat(result.output).contains("Execution failed for task '$PAYMENT_TASK'")
        }

        @Test
        fun `it should add the violations to the aggregated reports`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(project(":ledger", "persistenceApiElements"))""")

            validate().buildAndFail()

            val issues = rootReportFolder.resolve("gl-code-quality-report.json").readJsonArray()
            assertThat(issues.single()["check_name"]).isEqualTo("HiddenComponentDependency")
        }

        @Test
        fun `it should aggregate the violations of both validations`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(project(":ledger", "persistenceApiElements"))""")
            projectFolder.resolve("payment/src/persistence/java/wrong/Wrong.java").write("package wrong;")

            gradleRunner.withArguments("validateComponentDependencies", "validatePackageStructure", "--continue").buildAndFail()

            val issues = rootReportFolder.resolve("gl-code-quality-report.json").readJsonArray()
            assertThat(issues.map { it["check_name"] }).containsExactly("HiddenComponentDependency", "InvalidPackageName")
        }

        @Test
        fun `it should report each violation of a build file once with its own fingerprint`() {
            sourceSetLayoutBuild(
                """
                "persistenceImplementation"(project(":ledger", "persistenceApiElements"))
                "persistenceRuntimeOnly"(project(":ledger", "persistenceRuntimeElements"))
                "apiImplementation"(project(":ledger", "persistenceApiElements"))
                """
            )

            validate().buildAndFail()

            val fingerprints = paymentReportFolder.readCodeQualityIssues().map { it["fingerprint"] }
            assertThat(fingerprints).hasSize(2).doesNotHaveDuplicates()
        }

        @Test
        fun `it should report absolute paths for a module outside the root directory`() {
            val outsideBuildFile = tempFolder.resolve("outside/payment/build.gradle.kts")
            outsideBuildFile.write(dependenciesBlock(""""persistenceImplementation"(project(":ledger", "persistenceApiElements"))"""))
            sourceSetLayoutBuild("", """module("payment", projectDir = "../outside/payment", template = layers)""")

            validate().buildAndFail()

            val reportFolder = tempFolder.resolve("outside/payment/build/reports/arciphant")
            val expectedPath = outsideBuildFile.canonicalFile.toPath()
            assertThat(reportFolder.readSarifResults().single().uri()).isEqualTo(expectedPath.toUri().toASCIIString())
            assertThat(reportFolder.readCodeQualityIssues().single().map("location")["path"]).isEqualTo(expectedPath.toString())
        }

        @Test
        fun `it should reuse the configuration cache`() {
            sourceSetLayoutBuild(""""persistenceImplementation"(arciphant.component("ledger:api"))""")
            val arguments = arrayOf("validateComponentDependencies", "--configuration-cache", "--configuration-cache-problems=fail")
            gradleRunner.withArguments(*arguments).build()

            val result = gradleRunner.withArguments(*arguments).build()

            assertThat(result.output).contains("Reusing configuration cache.")
            assertThat(result.task(PAYMENT_TASK)?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }
    }

    private fun validate() = gradleRunner.withArguments("validateComponentDependencies")

    /** The compilation of the class in 'payment' fails without the wiring to the library 'shared'. */
    private fun writeClassUsingLibrary(sourceFolder: (String) -> String) {
        projectFolder.resolve("${sourceFolder("shared")}/example/shared/Repository.java")
            .write("package example.shared; public class Repository {}")
        projectFolder.resolve("${sourceFolder("payment")}/example/payment/PaymentRepository.java")
            .write("package example.payment; public class PaymentRepository extends example.shared.Repository {}")
    }

    /** The modules 'payment' and 'ledger', each with the exposed component 'api' and the hidden component 'persistence'. */
    private fun sourceSetLayoutBuild(
        paymentDependencies: String,
        paymentModule: String = """module("payment", template = layers)""",
        bundle: String = "",
    ) {
        arciphantBuild(
            """
            sourceSetComponentLayout()
            $LAYERS
            $paymentModule
            module("ledger", template = layers)
            $bundle
            """
        )
        if (paymentDependencies.isNotEmpty()) {
            projectFolder.resolve("payment/build.gradle.kts").write(dependenciesBlock(paymentDependencies))
        }
    }

    // the plugin is applied by the root project, so the module's build script has no accessor for 'implementation'
    private fun dependenciesBlock(dependencies: String) =
        "val implementation by configurations\ndependencies {\n$dependencies\n}\n"

    private fun arciphantBuild(arciphantConfiguration: String) {
        projectFolder.resolve("settings.gradle.kts").write(
            """
            plugins {
                id("ch.ergon.arciphant")
            }

            arciphant {
                $arciphantConfiguration
            }
            """
        )
        projectFolder.resolve("build.gradle.kts").write(
            """
            allprojects {
                pluginManager.apply("java-library")
                repositories { mavenCentral() }
            }
            """
        )
    }

    private fun File.write(content: String) {
        parentFile.mkdirs()
        writeText(content.trimIndent())
    }

    private fun File.readSarifResults(): List<Map<*, *>> {
        val report = JsonSlurper().parse(resolve("validateComponentDependencies.sarif")) as Map<*, *>
        return report.list("runs").single().list("results")
    }

    private fun File.readCodeQualityIssues() = resolve("component-dependencies-code-quality-report.json").readJsonArray()

    @Suppress("UNCHECKED_CAST")
    private fun File.readJsonArray() = JsonSlurper().parse(this) as List<Map<*, *>>

    private fun Map<*, *>.uri() = list("locations").single().map("physicalLocation").map("artifactLocation")["uri"]

    private fun Map<*, *>.map(key: String) = this[key] as Map<*, *>

    @Suppress("UNCHECKED_CAST")
    private fun Map<*, *>.list(key: String) = this[key] as List<Map<*, *>>

    private companion object {
        const val PAYMENT_TASK = ":payment:validateComponentDependencies"
        const val PERSISTENCE_VIOLATION =
            "component 'persistence' of module 'payment' must not depend on component 'persistence' of module 'ledger', because that component is not exposed."
        const val LAYERS =
            """val layers = template().createComponent("api").createComponent("persistence", dependencies = setOf("api"), exposed = false)"""
        val MODULE_USING_LIBRARY = """
            $LAYERS
            val shared = library("shared", template = layers, optIn = true)
            module("payment", template = layers).usesLibraries(shared)
        """
    }
}
