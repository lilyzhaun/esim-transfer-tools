// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.hook

/** Names are lookup candidates. The running host's interfaces select the actual bindings. */
internal class GmsSymbols(private val types: Map<String, String>) {
    fun type(name: String) = types[name] ?: name

    fun method(owner: String, name: String): String {
        if (type(owner) != currentTypes[owner]) return name
        return currentMethods["$owner.$name"] ?: name
    }

    fun field(runtimeOwner: String, name: String): String {
        val owner = currentOwners[runtimeOwner] ?: return name
        if (type(owner) != runtimeOwner) return name
        return currentFields["$owner.$name"] ?: name
    }

    companion object {
        private val currentTypes = mapOf(
            "avf" to "atg", "cdut" to "cefm", "cdvd" to "cefx", "cdwe" to "cehb",
            "cdzc" to "cejz", "cdzl" to "ceki", "cdzm" to "cekj", "cebe" to "cemb",
            "cegv" to "ceti", "cegz" to "cetm", "cehf" to "cets", "cehp" to "ceuc",
            "ceiz" to "cevs", "cejo" to "cewh", "cejs" to "cewm", "eclc" to "ediv",
            "ifec" to "igjq", "kaqj" to "kcff", "wwj" to "wya", "wwk" to "wyb",
            "wwn" to "wye", "wwv" to "wym", "wxa" to "wyr", "wxd" to "wyu", "wxm" to "wzd")
        private val currentMethods = mapOf("cdut.h" to "j", "cejs.n" to "o", "cejs.B" to "D")
        private val currentFields = mapOf("cdvd.c" to "d", "cdvd.g" to "h")
        private val currentOwners = currentTypes.entries.associate { (old, current) -> current to old }

        val original = GmsSymbols(emptyMap())
        val renamed = GmsSymbols(currentTypes)
    }
}
