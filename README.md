# Arciphant

[![Logo](logo.png)](https://ergon.github.io/arciphant)

Arciphant is a Gradle **settings plugin** for projects built from many modules that share the same technical
structure: moduliths, Clean Architecture, Hexagonal Architecture and friends. Instead of maintaining dozens of
`include(...)` statements and near-identical `build.gradle.kts` files, you describe that structure once, as a
template, directly in `settings.gradle.kts`:

```kotlin
arciphant {
    val moduleTemplate = template()
        .createComponent(name = "domain")
        .createComponent(name = "application", apiDependencies = setOf("domain"))
        .createComponent(name = "web", dependencies = setOf("application"))

    module(name = "orders", template = moduleTemplate)
    module(name = "customers", template = moduleTemplate)

    bundle(name = "my-app")
}
```

From this single declaration Arciphant generates the whole multi-project build: the projects, their folders on disk
and every dependency between the components. No `build.gradle.kts` per component, no duplicated build logic.

## Why Arciphant

- **Templates instead of boilerplate.** Define your architecture style once; Arciphant generates projects, plugins and
  dependencies from it. In the project layout, most components need no build script, and adding a module is a
  one-liner.
- **Dependencies wired automatically.** Component dependencies become `implementation` and `api` dependencies, shared
  libraries are exposed to every module or to the modules that choose them, and test fixtures work out of the box.
- **The compiler enforces the architecture.** Components are separate build units, so code that violates the declared
  dependencies does not even compile. Framework code stays on the classpath of the components that declare it.
- **Clean package structure enforced.** The `validatePackageStructure` task checks that code lives where your module structure
  prescribes. No ArchUnit needed for the basics.
- **Source set layout wired correctly.** Arciphant wires source sets, classpaths and tasks (`test` also runs the tests
  of every component) and associates the Kotlin compilations, so tests can access `internal` declarations, in Gradle
  and in IntelliJ.
- **Ready for Configuration Cache and Isolated Projects.** The generated build configuration meets their requirements,
  in both component layouts.

## Documentation

See the [Arciphant documentation](https://ergon.github.io/arciphant) for setup, a quickstart, the concepts and the DSL
reference.

## Repository layout

- `arciphant-gradle-plugin/` – the plugin
- `arciphant-project-demo/`, `arciphant-source-set-demo/` – a demo application, once per component layout
- `examples/` – small, feature-focused example builds
- `docs/` – user documentation

## About the project

Arciphant is written in Kotlin, developed by [Ergon Informatik AG](https://www.ergon.ch) and released under the
[MIT License](LICENSE). The publisher does *not* guarantee active maintenance and further development; we work on the
plugin to the extent that we need for our own projects.

The name combines **arc**hitecture and ele**phant**, the elephant being both a metaphor for a large project and a nod
to the Gradle logo.

![Gradle](https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-B125EA?style=for-the-badge&logo=kotlin&logoColor=white)
![MIT License](https://img.shields.io/badge/License-MIT-green?style=for-the-badge)
