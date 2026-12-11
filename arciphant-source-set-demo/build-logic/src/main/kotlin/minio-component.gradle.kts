// Component plugin, registered for the 'filestore' component in the Arciphant DSL (settings.gradle.kts). Arciphant applies
// it to every module project containing the component, after creating the component's source sets — so the plugin
// can configure them by name. It needs no 'plugins' block: the JVM plugin is already applied.

dependencies {
    "filestoreImplementation"(lib("minio"))
}
