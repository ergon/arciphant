package ch.ergon.arciphant.util

import org.gradle.api.DefaultTask
import org.gradle.api.tasks.Internal
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Base class; caching is decided by the concrete task.")
abstract class SimpleTask : DefaultTask() {

    @get:Internal
    protected val projectPath: String get() = path.removeSuffix(":$name").ifEmpty { ":" }

}