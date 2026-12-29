// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.hook

import android.content.Context
import android.net.Network
import android.telephony.SubscriptionInfo
import dev.quicktransfer.app.core.Contract
import java.lang.reflect.Modifier

/** Inspect metadata only. Never invoke a service, initialize a host class or install a hook to test a candidate. */
internal class GmsCompatibility(private val lookup: (String) -> Class<*>) {
    constructor(loader: ClassLoader) : this({ Class.forName(it, false, loader) })

    class Mismatch(val component: String, val ambiguous: Boolean, cause: Throwable? = null) :
        ReflectiveOperationException(component, cause)

    private val int = Int::class.javaPrimitiveType!!
    private val bool = Boolean::class.javaPrimitiveType!!
    private val string = String::class.java
    private val context = Context::class.java
    private val subscription = SubscriptionInfo::class.java

    fun resolve(): GmsReflection {
        val names = mutableMapOf<String, String>()
        // Keep related owners together; unrelated components may change in different updates.
        fun bind(component: String, vararg owners: String, check: GmsReflection.(MutableMap<String, String>) -> Unit) {
            val selected = select(component, owners, check)
            if (selected.values.any { it in names.values } || selected.values.distinct().size != selected.size) {
                throw Mismatch(component, ambiguous = true)
            }
            names.putAll(selected)
        }
        bind("源设备验证", "ceiz", "avf") {
            val source = type(Contract.SOURCE_IMPL)
            val owner = member(type("ceiz"), "a")
            require(!Modifier.isStatic(owner.modifiers) && owner.type.isAssignableFrom(source))
            instanceMethod("ceiz", "c", type("avf"))
            instanceMethod("ceiz", "a", int, CharSequence::class.java)
        }
        bind("线路与运营商", "cejo", "cejs", "kaqj") {
            require(staticMethod("cejo", "d") == type("cejo"))
            require(instanceMethod("cejo", "b", int, bool) == type("com.google.android.gms.esim.CarrierInfo"))
            require(List::class.java.isAssignableFrom(staticMethod("cejs", "n", List::class.java)))
            require(staticMethod("cejs", "B", int) == bool)
        }
        bind("转移会话", "cdut", "cdvd", "cdwe", "cdzc", "cdzm", "cebe", "eclc") {
            val session = type("cdvd")
            session.getDeclaredConstructor()
            require(staticMethod("cdvd", "a") == session)
            instanceMethod("cdvd", "n", int)
            // The same physical field can be a role or connection state in another layout.
            instanceField(session, "c", string)
            instanceField(session, "g", int)
            require(staticMethod("cdut", "h", context) == type("cdut"))
            type("cdut").getDeclaredConstructor(context)
            type("cdzm").getDeclaredConstructor(context)
            instanceMethod("cdzm", "c", type("com.google.android.gms.esim.ProfileTransferData"))
            instanceMethod("cdwe", "a", type("com.google.android.gms.esim.internal.MessagePayload"))
            instanceField(type("cdwe"), "k", int)
            instanceField(type("cebe"), "a", int)
            staticMethod("eclc", "b", ByteArray::class.java)
            type("cdzc").getDeclaredField("e")
        }
        bind("线路资格", "cehp", "ifec") { types ->
            val device = type("com.google.android.gms.esim.DeviceInfo")
            val carrier = type("com.google.android.gms.esim.CarrierInfo")
            val profile = type("com.google.android.gms.esim.ProfileTransferData")
            require(staticMethod("cehp", "g", context) == type("cehp"))
            require(instanceMethod("cehp", "b", subscription) == device)
            val features = linkedType(types, "ifec", "cehp", "d", subscription, string, null, device, bool)
            val factory = features.declaredMethods.single { method ->
                Modifier.isStatic(method.modifiers) && method.name == "G" && method.parameterCount == 1 &&
                    method.parameterTypes.single().isAssignableFrom(ArrayList::class.java)
            }
            require(features.isAssignableFrom(factory.returnType))
            require(instanceMethod("cehp", "d", subscription, string, features, device, bool) == profile)
            instanceMethod("cehp", "p", int, int, Long::class.javaPrimitiveType!!, bool, carrier, bool)
            for (name in listOf("b", "c", "d", "e")) instanceField(device, name, string)
        }
        bind("配置下载", "cegv", "cdzl", "cehf", "cegz") { types ->
            val profile = type("com.google.android.gms.esim.ProfileTransferData")
            val listener = linkedType(types, "cdzl", "cegv", "a", context, profile, Network::class.java, null, string)
            staticMethod("cegv", "a", context, profile, Network::class.java, listener, string)
            val result = instanceMethod("cehf", "c", int)
            require(result != Void.TYPE && result == instanceMethod("cehf", "d"))
            for (name in listOf("q", "u", "v", "w", "x")) instanceField(type("cehf"), name, string)
            require(staticMethod("cehf", "l", int) == bool && staticMethod("cehf", "j", int) == bool)
            declared("cegz", "a")
        }
        bind("运营商请求", "wwk", "wwn", "wwj", "wwv") { types ->
            val request = linkedType(types, "wwn", "wwk", "a", List::class.java, null)
            val operation = linkedType(types, "wwj", "wwk", "b", string, request, null)
            require(instanceMethod("wwk", "b", string, request, operation) == string)
            instanceMethod("wwk", "a", List::class.java, request)
            instanceField(request, "e", string)
            for (name in listOf("a", "n", "o", "p", "s", "t", "u", "w", "x")) instanceField(operation, name, string)
            val ids = member(operation, "q")
            require(!Modifier.isStatic(ids.modifiers) && List::class.java.isAssignableFrom(ids.type))
            declared("wwv", "e", string, string, string, string)
        }
        bind("请求日志", "wxm", "wxa", "wxd") { types ->
            declared("wxm", "a", string)
            val input = linkedType(types, "wxd", "wxa", "a", null, int)
            for (name in listOf("a", "b", "c", "d", "e", "f")) require(!Modifier.isStatic(member(input, name).modifiers))
            require(Map::class.java.isAssignableFrom(member(input, "d").type))
            declared("wxa", "a", input, int)
        }
        return GmsReflection(GmsSymbols(names.toMap()), lookup)
    }

    // A linked parameter can be renamed independently. Only follow a unique descriptor on an audited owner.
    private fun GmsReflection.linkedType(types: MutableMap<String, String>, key: String, owner: String,
        method: String, vararg signature: Class<*>?): Class<*> {
        val slot = signature.indices.single { signature[it] == null }
        val candidates = type(owner).declaredMethods.filter { candidate ->
            candidate.name == method && candidate.parameterCount == signature.size &&
                candidate.parameterTypes.withIndex().all { (index, parameter) ->
                    if (index == slot) !parameter.isPrimitive && parameter != Any::class.java else parameter == signature[index]
                }
        }
        val linked = candidates.singleOrNull()?.parameterTypes?.get(slot)
            ?: throw NoSuchMethodException("$owner.$method: ${candidates.size} matching descriptors")
        if (linked.name != types[key]) {
            require(lookup(linked.name) === linked)
            types[key] = linked.name
        }
        return linked
    }

    private fun select(component: String, owners: Array<out String>,
        check: GmsReflection.(MutableMap<String, String>) -> Unit): Map<String, String> {
        var match: Map<String, String>? = null
        val failures = mutableListOf<Throwable>()
        for (candidate in listOf(GmsSymbols.original, GmsSymbols.renamed)) {
            val bindings = owners.associateWithTo(mutableMapOf(), candidate::type)
            try {
                GmsReflection(candidate, lookup).check(bindings)
            } catch (error: Exception) {
                failures.add(error)
                continue
            } catch (error: LinkageError) {
                failures.add(error)
                continue
            }
            if (match != null) throw Mismatch(component, ambiguous = true)
            match = bindings
        }
        return match ?: throw Mismatch(component, ambiguous = false, cause = failures.first()).apply {
            failures.drop(1).forEach(::addSuppressed)
        }
    }

    private fun GmsReflection.instanceField(owner: Class<*>, name: String, expected: Class<*>) {
        val field = member(owner, name)
        require(!Modifier.isStatic(field.modifiers) && field.type == expected) { "${owner.name}.$name" }
    }

    private fun GmsReflection.instanceMethod(owner: String, name: String, vararg parameters: Class<*>): Class<*> {
        val method = declared(owner, name, *parameters)
        require(!Modifier.isStatic(method.modifiers)) { "$owner.$name" }
        return method.returnType
    }

    private fun GmsReflection.staticMethod(owner: String, name: String, vararg parameters: Class<*>): Class<*> {
        val method = declared(owner, name, *parameters)
        require(Modifier.isStatic(method.modifiers)) { "$owner.$name" }
        return method.returnType
    }
}
