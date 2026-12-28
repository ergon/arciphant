# AGENTS.md

## Repository Overview

Arciphant is a Gradle **settings** plugin (plugin ID `ch.ergon.arciphant`) that lets projects declare their module
structure with a DSL directly in `settings.gradle.kts`: module *templates* define the technical structure (components +
dependencies), modules are instantiated from templates, and Arciphant generates and configures the Gradle multi-project
structure from that.

The repository root is a composite build (via `includeBuild`) with **no tasks of its own**:

- `arciphant-gradle-plugin/`: the plugin itself (Kotlin).
- `arciphant-project-demo/`: example app "Online Learning Platform" (Kotlin + Spring Boot) with component layout
  **project**.
- `arciphant-source-set-demo/`: the same example app with component layout **source set** (components are source sets
  inside one Gradle project per module).
- `examples/`: small, feature-focused example builds (one folder per feature), as opposed to the two complete demo apps.
- `docs/`: user documentation ([Blume](https://useblume.dev), published to GitHub Pages).

## Build and Verification

Always target a sub-build with `-p` when invoking Gradle from the repository root:

```bash
./gradlew -p arciphant-gradle-plugin build          # build + test the plugin
./gradlew -p arciphant-gradle-plugin test           # plugin tests only
./gradlew -p arciphant-project-demo build           # build + test the demo with component layout 'project'
./gradlew -p arciphant-source-set-demo build        # build + test the demo with component layout 'source set'
./gradlew -p arciphant-gradle-plugin :publishAllPublicationsToLocalRepository  # publish to build/publishedPlugin
```

Use the narrowest relevant verification while developing, then run the affected sub-build's `build` task before handing
off substantial changes. Changes that can affect generated project structure or DSL behavior should also be verified
against both demo projects.

The JDK toolchain is 25, but the JVM target must remain **17** so the plugin works on Java 17 and newer
(`jvmTargetValidationMode = ERROR`); do not raise the JVM target.

`ArciphantSettingsPluginTest` is a Gradle TestKit (`GradleRunner`) functional test. Build the plugin project with Gradle
before running this test from IntelliJ.

## Plugin Architecture

The entry point is `arciphant-gradle-plugin/src/main/kotlin/ch/ergon/arciphant/ArciphantPlugin.kt`. It implements
`Plugin<Settings>` and is applied from `settings.gradle.kts`, not `build.gradle.kts`.

Lifecycle:

1. On apply, register the `arciphant { ... }` DSL extension.
2. In `settingsEvaluated`, load the DSL into `ModuleRepository` and `GlobalSettingsRepository`, convert it to
   `GradleProjectConfig` instances, create project directories, and call `include()` for each project.
3. Depending on the component layout, apply convention plugins and dependencies via `ProjectLayoutConfigurer` (in
   `allprojects.beforeEvaluate`) or `SourceSetLayoutConfigurer` (in `gradle.lifecycle.beforeProject`).
4. In `gradle.lifecycle.beforeProject`, register `validatePackageStructure` and `validateComponentDependencies` on every
   project; on the root project, each of the two aggregates the validation of all projects.
5. In `projectsLoaded`, register the root task `projectDependencies`.

Preserve these dependency mappings and defaults:

- `dependencies` maps to `implementation`.
- `apiDependencies` maps to `api`.
- Every component of a module receives an `api` dependency on the same-named component of each used library; a domain
  module uses every library without `optIn`.
- A `bundle` without `includes` depends on all functional modules.

## Implementation Conventions

- Keep declarations `internal` by default outside the public DSL (package `dsl`).
- Prefer extension functions to utility classes.
- Use named arguments in DSL calls.
- Use JUnit 5 and AssertJ for tests.
- Name tests with backtick strings such as `` `it should ...` ``.
- Group related tests in `@Nested` inner classes.
- For parameterized cases, use the `dynamicTest` helper from
  `arciphant-gradle-plugin/src/test/kotlin/ch/ergon/arciphant/util/DynamicTestExtension.kt`.
- Preserve existing behavior unless the task explicitly requests a behavioral change; add or update focused tests for
  changed behavior.

## Demo Projects

Both demo projects implement the same "Online Learning Platform" module structure, one per component layout.

- Treat `arciphant-project-demo/settings.gradle.kts` as the canonical DSL example for the project layout, and
  `arciphant-source-set-demo/settings.gradle.kts` as the canonical example for the source set layout
  (`sourceSetComponentLayout()`). Layout-specific conventions are in each demo's own `AGENTS.md` — read it before
  changing that demo.
- Convention plugins live in each demo's `build-logic/` included build.
- Keep the two demos structurally in sync: a change to the module structure of one demo should normally be mirrored in
  the other.
- `compileKotlin` depends on `validatePackageStructure`, so every demo build validates the package structure.

## Documentation

```bash
cd docs
npm run dev      # serve locally
npm run build    # strict build
```

`docs/dist/` and `docs/.blume/` are generated output (gitignored). Never edit them by hand; regenerate with
`npm run build`.

## Planning Files

Write design documents to `superpowers/specs/` and implementation plans to `superpowers/plans/`, not to
`docs/superpowers/`. The folder `superpowers/` is gitignored: never commit these files.

## Commits

Write commit messages as short imperative sentences ending with a period, for example: `Fix docs.`
