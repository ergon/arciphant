# Source set layout demo

- Components live under `src/<component>/` of the module project; component names are **lowerCamelCase** (e.g.
  `webApi`) because they become source set names.
- Every module project has a `build.gradle.kts` applying a convention plugin: `common-module` for functional modules,
  `bundle-module` for the bundle; both build on the base `module` plugin (Kotlin plugin + `validatePackageStructure`
  hook).
- Component plugins registered in the DSL (e.g. `jooq-component`) are applied to the module project once the JVM plugin
  is present, after the component source sets exist — they address the component configurations by name
  (`dbImplementation`) and have no `plugins` block.
- Module-wide dependencies are declared via Arciphant's shared configurations; the Spring plugins are applied by the
  root `build.gradle.kts` via `subprojects`.
- Do not apply the convention plugins from a root `subprojects`/`allprojects` block: at that point neither the version
  catalog extension exists on the subproject, nor can eagerly declared component configurations be assumed.
