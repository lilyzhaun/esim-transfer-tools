// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private val terminalPhases = setOf(Phase.ISSUED, Phase.FAILED, Phase.CANCELLED)
val TransferRecord.canDeleteFromHistory: Boolean get() = phase in terminalPhases

internal const val UNKNOWN_TASK_STATE = "部分记录无法确认转移状态，已暂停新申请。请刷新原服务并核对未完成任务"

internal fun Any.mayHidePendingTask(): Boolean {
    if (this !is JSONObject) return true
    if (optJSONObject("source") != null && !isGmsRecord()) return false
    return terminalPhases.none { it.name == optString("phase") }
}

/** Reserve space for every unresolved task before trimming recent terminal results. */
internal fun Collection<TransferRecord>.recentHistory(): List<TransferRecord> {
    val ordered = sortedByDescending { it.createdAt }
    if (size <= 50) return ordered
    val available = (50 - count { !it.canDeleteFromHistory }).coerceAtLeast(0)
    val recent = ordered.asSequence().filter { it.canDeleteFromHistory }.take(available).map { it.id }.toSet()
    return ordered.filter { !it.canDeleteFromHistory || it.id in recent }
}

internal val taskIdPattern = Regex("[A-Za-z0-9-]{1,80}")

/** Tolerant only for reading history. Live requests and replies still use the strict decoders. */
internal fun JSONObject.historyRecord(): TransferRecord? {
    if (!isGmsRecord()) return null
    if (!taskIdPattern.matches(opt("id") as? String ?: return null)) return null
    return try { TransferRecord.parse(this) }
    catch (_: JSONException) { null }
    catch (_: IllegalArgumentException) { null }
}

internal fun JSONArray?.historyRecords(onUnknown: () -> Unit = {}): List<TransferRecord> = if (this == null) emptyList() else
    (0 until length()).mapNotNull {
        val row = opt(it) ?: JSONObject.NULL
        val record = (row as? JSONObject)?.historyRecord()
        if (record == null && row.mayHidePendingTask()) onUnknown()
        record
    }
