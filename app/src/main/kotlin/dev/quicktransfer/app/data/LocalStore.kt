// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.data

import android.content.Context
import dev.quicktransfer.app.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class DeviceSaveConflict(message: String) : IllegalStateException(message)

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("local_library", Context.MODE_PRIVATE)
    private val unreadTargets = mutableListOf<Any>()
    private val unreadRecords = mutableListOf<Any>()
    private val targetsMutable = MutableStateFlow(readRows("targets", unreadTargets, TargetDevice::id) { row ->
        TargetDevice.parse(row).takeIf { it.id.isNotBlank() && IdentityRules.valid(it.eid, it.imei) }
    })
    private val deletedRecords = prefs.getStringSet("deleted_records", emptySet()).orEmpty().toMutableSet()
    private val recordsMutable = MutableStateFlow(readRows("records", unreadRecords, TransferRecord::id, JSONObject::historyRecord)
        .filterNot { it.id in deletedRecords }.recentHistory())
    val targets = targetsMutable.asStateFlow()
    val records = recordsMutable.asStateFlow()
    /** A newer, readable copy from the owning host can resolve a damaged cache row. */
    @Synchronized fun checkHistory() {
        check(unreadRecords.none { raw ->
            if (!raw.mayHidePendingTask()) return@none false
            val row = raw as? JSONObject ?: return@none true
            val id = row.optString("id")
            id !in deletedRecords && recordsMutable.value.none { known ->
                known.id == id && known.executionMode == row.optString("executionMode", ExecutionMode.GMS.name) &&
                    known.updatedAt >= row.optLong("updatedAt")
            }
        }) { UNKNOWN_TASK_STATE }
    }
    // Preserve unknown rows across edits, including records belonging to a different distribution.
    private fun <T : Any> readRows(key: String, unread: MutableList<Any>, id: (T) -> String, parse: (JSONObject) -> T?): List<T> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        val rows = try { JSONArray(raw) } catch (_: JSONException) { unread.add(raw); return emptyList() }
        val seen = mutableSetOf<String>()
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.opt(i) ?: JSONObject.NULL
                val value = try { (row as? JSONObject)?.let(parse) } catch (_: JSONException) { null }
                if (value == null || !seen.add(id(value))) unread.add(row) else add(value)
            }
        }
    }

    @Synchronized fun save(device: TargetDevice, replace: TargetDevice? = null): TargetDevice {
        require(IdentityRules.valid(device.eid, device.imei))
        val existing = targetsMutable.value.firstOrNull { it.eid == device.eid && it.id != device.id }
        if (existing != replace) throw DeviceSaveConflict("设备列表已变化，请重新核对后保存")
        val updated = device.copy(id = existing?.id ?: device.id, name = device.name.trim().take(80).ifBlank { "目标设备" })
        val remaining = targetsMutable.value.filterNot { it.id == updated.id || it.id == device.id }
        if (remaining.size >= 100) throw DeviceSaveConflict("最多保存 100 台设备，请先移除不再使用的设备")
        writeTargets(remaining + updated)
        return updated
    }
    @Synchronized fun delete(id: String) = writeTargets(targetsMutable.value.filterNot { it.id == id })
    private fun writeTargets(devices: List<TargetDevice>) {
        if (targetsMutable.value == devices) return
        prefs.edit().putString("targets", JSONArray(devices.map(TargetDevice::json) + unreadTargets).toString()).apply()
        targetsMutable.value = devices
    }
    private fun storedRecords(records: List<TransferRecord>) = JSONArray(records.map(TransferRecord::json) + unreadRecords).toString()
    @Synchronized fun deleteRecord(id: String) {
        val record = recordsMutable.value.firstOrNull { it.id == id } ?: return
        check(record.canDeleteFromHistory) { "请先完成或结束任务，再删除记录" }
        deletedRecords += id
        recordsMutable.value = recordsMutable.value.filterNot { it.id == id }
        prefs.edit().putStringSet("deleted_records", deletedRecords.toSet())
            .putString("records", storedRecords(recordsMutable.value)).apply()
    }
    @Synchronized fun isRecordDeleted(id: String) = id in deletedRecords
    @Synchronized fun merge(records: List<TransferRecord>) {
        if (records.isEmpty() || records == recordsMutable.value) return
        val merged = recordsMutable.value.associateBy { it.id }.toMutableMap()
        records.forEach { incoming ->
            if (incoming.id in deletedRecords) return@forEach
            val previous = merged[incoming.id]
            if (previous?.phase == Phase.ISSUED && incoming.phase != Phase.ISSUED) return@forEach
            if (previous == null || incoming.updatedAt >= previous.updatedAt) merged[incoming.id] = incoming
        }
        val next = merged.values.recentHistory()
        if (next == recordsMutable.value) return
        prefs.edit().putString("records", storedRecords(next)).apply()
        recordsMutable.value = next
    }
}
