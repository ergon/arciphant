# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Arciphant is a Gradle **settings** plugin (plugin ID `ch.ergon.arciphant`) that lets projects declare their module
structure with a DSL directly in `settings.gradle.kts`: module *templates* define the technical structure (components +
dependencies), modules are instantiated from templates, and Arciphant generates the Gradle multi-project structure from
that.

Five parts (the root is a composite build via `includeBuild`):

- `arciphant-gradle-plugin/` — the plugin itself (Kotlin)
- `arciphant-project-demo/` — example app "Online Learning Platform" (Kotlin + Spring Boot) with component layout
  **project**, reference for DSL usage
- `arciphant-source-set-demo/` — the same example app with component layout **source set** (components are source sets
  inside one Gradle project per module)
- `examples/` — small, feature-focused example builds (one folder per feature), as
  opposed to the two complete demo apps
- `docs` — user documentation ([Blume](https://useblume.dev), published to GitHub Pages)

## Build & Test Commands

The root build has **no tasks of its own** — always target a sub-build with `-p`:

```bash
./gradlew -p arciphant-gradle-plugin build          # build + test the plugin
./gradlew -p arciphant-gradle-plugin test           # plugin tests only
./gradlew -p arciphant-project-demo build           # build + test the demo project with component layout 'project'
./gradlew -p arciphant-source-set-demo build        # build + test the demo project with component layout 'source set'
./gradlew -p arciphant-gradle-plugin :publishAllPublicationsToLocalRepository  # publish to build/publishedPlugin
```

- JDK: toolchain 21, but the JVM target is intentionally **17** so the plugin works on Java 17+
  (`jvmTargetValidationMode = ERROR` — do not raise the target).
- Docs: `cd docs && npm run dev` serves them; `npm run build` builds them (strict).

## Architecture (plugin)

Entry point: `arciphant-gradle-plugin/src/main/kotlin/ch/ergon/arciphant/ArciphantPlugin.kt` — a `Plugin<Settings>`,
applied in `settings.gradle.kts` (not `build.gradle.kts`).

Flow: the `arciphant { … }` DSL extension is registered on apply → in `settingsEvaluated`, the DSL is loaded into the
internal model (`ModuleRepository`, `GlobalSettingsRepository`), converted to `GradleProjectConfig`s, project folders
are created, and each project is `include()`d → depending on the component layout, `ProjectLayoutConfigurer` (in
`allprojects.beforeEvaluate`) or `SourceSetLayoutConfigurer` (in `gradle.lifecycle.beforeProject`) applies
convention plugins and dependencies to each project → in `projectsLoaded`, the root tasks `validatePackageStructure` and
`projectDependencies` are registered.

Mapping rules: `dependencies` → `implementation`, `apiDependencies` → `api`; every component of a domain module automatically
gets an `api` dependency on the same-named library component; a `bundle` without `includes` depends on all functional
modules.

## Demo Projects

Both demos implement the same "Online Learning Platform" module structure, once per component layout:

- `arciphant-project-demo/settings.gradle.kts` is the canonical DSL example (project layout);
  `arciphant-source-set-demo/settings.gradle.kts` is the canonical example for the source set layout
  (`sourceSetComponentLayout()`). Layout-specific conventions are in each demo's own `CLAUDE.md`.
- Convention plugins live in each demo's `build-logic/` (included build).
- `compileKotlin` depends on `validatePackageStructure`, so every build validates the package structure (in both demos).

## Conventions & Gotchas

- Tests: JUnit 5 + AssertJ; test names are backtick strings (`` `it should …` ``), grouped with `@Nested` inner classes;
  parameterized tests use the `dynamicTest` helper in `src/test/kotlin/ch/ergon/arciphant/util/DynamicTestExtension.kt`.
- `ArciphantSettingsPluginTest` is a functional test using Gradle TestKit (`GradleRunner`); build the project with
  Gradle before running it from IntelliJ.
- Code style: `internal` by default outside the DSL, extension functions instead of utility classes, named arguments in
  DSL calls.
- Docs output (`docs/dist/`, `docs/.blume/`) is **generated** (gitignored) — never edit it by hand, regenerate via
  `npm run build`.
- Commit messages: short imperative sentence ending with a period (e.g. "Fix docs.").
