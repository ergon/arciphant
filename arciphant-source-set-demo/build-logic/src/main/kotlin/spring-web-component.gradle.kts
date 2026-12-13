// Component plugin, registered for the 'web' and 'webApi' components in the Arciphant DSL (settings.gradle.kts).
// Arciphant applies it to every module project containing one of these components, after creating the component
// source sets — so the plugin can configure them by name. It needs no 'plugins' block: the JVM plugin is already
// applied.
//
// A plugin is applied once per project, even if several components register it. A plugin shared by several
// components therefore configures each of them that exists in the module.
val sourceSetNames = the<SourceSetContainer>().names
listOf("web", "webApi").filter { it in sourceSetNames }.forEach { component ->
    dependencies {
        "${component}Implementation"(lib("spring-boot-starter-webmvc"))
        "${component}TestFixturesImplementation"(lib("spring-boot-starter-webmvc"))
        "${component}TestFixturesImplementation"(lib("spring-boot-starter-webmvc-test"))
    }
}
