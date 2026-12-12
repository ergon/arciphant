# Project layout demo

- One of the `build-logic/` convention plugins must appear with `apply false` in the settings `plugins` block,
  otherwise the plugins Arciphant applies programmatically (`pluginManager.apply(...)`) are not resolved (known
  workaround, see the docs).
- Component folders normally have **no** `build.gradle.kts` — Arciphant configures them. Only components with extra
  dependencies have one (e.g. `course/domain/build.gradle.kts`). Component-specific convention plugins (e.g.
  `spring-web-component`) are registered in the DSL.
