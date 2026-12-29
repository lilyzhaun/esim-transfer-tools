// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.data

import android.content.Context
import dev.quicktransfer.app.core.WebSheetEvent
import dev.quicktransfer.app.core.objects
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A carrier can finish while the GMS binder is disconnected. Retain that callback before IPC. */
internal class WebSheetOutbox(context: Context) {
    private val prefs = context.getSharedPreferences("websheet_results", Context.MODE_PRIVATE)
    data class Entry(val id: String, val task: String, val sheet: String, val event: String) {
        fun json() = JSONObject().put("id", id).put("task", task).put("sheet", sheet).put("event", event)
    }
    fun pending(task: String): List<Entry> = read().filter { it.task == task }
    fun add(task: String, sheet: String, event: String) = synchronized(prefs) {
        WebSheetEvent.parse(event)
        val entries = read()
        if (entries.any { it.task == task && it.sheet == sheet && it.event == event }) return
        check(entries.size < 32) { "待保存的验证结果过多，请先连接服务完成同步" }
        write(entries + Entry(UUID.randomUUID().toString(), task, sheet, event))
    }
    fun acknowledge(id: String, reply: JSONObject) = synchronized(prefs) {
        val entries = read()
        val entry = entries.singleOrNull { it.id == id } ?: return@synchronized
        val remaining = entries.filterNot { it.id == id }
        val rejected = reply.optBoolean("rejected")
        check(rejected || reply.opt("close") is Boolean) { "未收到有效的网页回执，请重试" }
        val closed = !rejected && reply.optBoolean("close")
        val (expired, pending) = remaining.partition { closed && it.task == entry.task && it.sheet == entry.sheet }
        val retained = if (rejected) listOf(entry) else expired
        if (retained.isEmpty()) return@synchronized write(pending)
        val reason = if (rejected) reply.optString("message") else "原验证页面已结束"
        val archive = JSONArray(prefs.getString("rejected", "[]")).objects() + retained.map { it.json().put("reason", reason) }
        check(prefs.edit().putString("pending", JSONArray(pending.map(Entry::json)).toString())
            .putString("rejected", JSONArray(archive.takeLast(32)).toString()).commit()) { "无法单独保存被拒绝的网页回调，请检查存储空间" }
    }
    fun reject(id: String, reason: String) = acknowledge(id, JSONObject().put("rejected", true).put("message", reason))
    private fun read() = JSONArray(prefs.getString("pending", "[]")).objects().map {
        Entry(it.getString("id"), it.getString("task"), it.getString("sheet"), it.getString("event"))
    }
    private fun write(entries: List<Entry>) {
        check(prefs.edit().putString("pending", JSONArray(entries.map(Entry::json)).toString()).commit()) { "无法保存网页验证结果，请检查存储空间" }
    }
}
