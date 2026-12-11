package ch.ergon.arciphant.core

import ch.ergon.arciphant.util.verify
import kotlin.reflect.KFunction
import kotlin.reflect.KProperty0

enum class ComponentLayout {
    PROJECT,
    SOURCE_SET;

    internal fun verifyConfigNotPresent(value: Any?, dslFn: KFunction<*>) =
        verifyConfigNotPresent(value, dslFn.name)

    internal fun <D> verifyConfigNotPresent(dslProperty: KProperty0<D>) =
        verifyConfigNotPresent(dslProperty.getter.call(), dslProperty.name)

    internal fun verifyConfigNotPresent(value: Any?, configName: String) {
        verify(value == null) { "'$configName' cannot be configured for component layout '$this'" }
    }
}
