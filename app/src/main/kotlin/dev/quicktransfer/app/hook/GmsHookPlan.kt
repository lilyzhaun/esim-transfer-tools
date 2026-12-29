// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.hook

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.error.XposedFrameworkError
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolve every target before touching the host. Partial registrations always pass through. */
internal class GmsHookPlan {
    private val hooks = linkedMapOf<Method, XposedInterface.Hooker>()
    @Volatile private var active = false

    fun intercept(target: Method, handler: XposedInterface.Hooker) {
        require(!Modifier.isAbstract(target.modifiers) && target !in hooks) { "Invalid hook target: $target" }
        hooks[target] = handler
    }

    fun install(module: XposedModule) = install { target, handler ->
        val handle = module.hook(target).intercept(handler)
        handle::unhook
    }

    internal fun install(register: (Method, XposedInterface.Hooker) -> (() -> Unit)) {
        check(!active && hooks.isNotEmpty())
        val undo = mutableListOf<() -> Unit>()
        try {
            for ((target, handler) in hooks) {
                undo += register(target) { chain -> if (active) handler.intercept(chain) else chain.proceed() }
            }
            active = true
        } finally {
            if (!active) for (unhook in undo.asReversed()) {
                // A failed unhook is still inert because active never became true.
                try { unhook() } catch (_: Exception) { } catch (_: XposedFrameworkError) { }
            }
        }
    }
}
