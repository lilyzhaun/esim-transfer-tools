// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.data

import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import dev.quicktransfer.app.core.*
import dev.quicktransfer.app.ipc.HostRegistry
import dev.quicktransfer.app.ipc.ITransferHost
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import java.io.OutputStream

/** Canonical user settings and complete history belong to the app, not an execution mode. */
class SharedUserData(context: Context, private val library: LocalStore, private val summaries: TaskLogStore) {
    val archives = TaskArchiveStore(context)
    private val noticeMutable = MutableStateFlow("")
    val notice = noticeMutable.asStateFlow()
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    internal fun checkHistory() {
        library.checkHistory()
    }
    fun start() {
        // Merge once off the UI thread. A slow export must not delay delivery of the next task state.
        scope.launch { HostRegistry.snapshots.onEach { snapshots ->
            library.merge(snapshots.values.flatMap { it.records })
        }.flowOn(Dispatchers.IO).conflate().collect { snapshots ->
            snapshots.forEach { (mode, snapshot) ->
                val records = snapshot.records.filterNot { library.isRecordDeleted(it.id) }
                records.forEach { archives.observe(it.id, snapshot.logRevisions[it.id] ?: 0L) }
                val host = HostRegistry.hostFor(mode) ?: return@forEach
                records.forEach { record ->
                    try {
                        if (archives.needsUpdate(record)) syncRecord(record, host, snapshot.supportsDetailedLogs,
                            snapshot.logRevisions[record.id] ?: 0L)
                    }
                    catch (error: Exception) { failed(error) }
                }
            }
        } }
    }

    suspend fun refreshHistory() {
        withContext(Dispatchers.IO) { HostRegistry.connection.value?.refresh() }
    }

    suspend fun taskLog(id: String, refresh: Boolean, supportsDetails: (TransferRecord) -> Boolean): TaskLog? =
        withContext(dispatcher) {
            if (refresh) library.records.value.firstOrNull { it.id == id }?.let { record ->
                refreshLog(record, supportsDetails(record) && archives.needsUpdate(record)) { summaries.read(id) != null }
            }
            summaries.read(id)
        }

    suspend fun exportTaskLog(id: String, allowOlder: Boolean = false, open: () -> OutputStream) = withContext(dispatcher) {
        val record = requireNotNull(library.records.value.firstOrNull { it.id == id }) { "任务不存在" }
        refreshLog(record, detailed = true) { archives.contains(id) && (allowOlder || !archives.needsUpdate(record)) }
        val latest = requireNotNull(library.records.value.firstOrNull { it.id == id }) { "任务不存在" }
        check(archives.contains(id)) { "详细日志尚未同步，请连接服务后重试" }
        check(allowOlder || !archives.needsUpdate(latest)) { "日志有新内容尚未同步，请连接原服务后重试" }
        open().use { archives.copyTo(id, it) }
    }

    /** A summary can satisfy a failed refresh, but only a complete archive can satisfy an export. */
    private suspend fun refreshLog(record: TransferRecord, detailed: Boolean, hasCopy: () -> Boolean) {
        val mode = ExecutionMode.parse(record.executionMode)
        val host = HostRegistry.hostFor(mode)
        val bytes = HostRegistry.snapshots.value[mode]?.logRevisions?.get(record.id) ?: 0L
        archives.observe(record.id, bytes)
        if (host == null) return
        try {
            syncRecord(record, host, detailed, bytes)
        } catch (error: Exception) {
            if (error is CancellationException || !hasCopy()) throw error
        }
    }

    private fun syncRecord(record: TransferRecord, host: ITransferHost, detailed: Boolean, bytes: Long) {
        if (library.isRecordDeleted(record.id)) return
        try {
            val log = TaskLog.parse(JSONObject(host.getTaskLog(record.id)))
            check(log.taskId == record.id) { "日志与任务不一致" }
            summaries.save(log)
            if (detailed) host.exportTaskLog(record.id)?.let { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { archives.save(record, it, bytes) }
            }
        } finally {
            if (library.isRecordDeleted(record.id)) deleteLogs(record.id)
        }
    }
    fun deleteLogs(id: String) { summaries.delete(id); archives.delete(id) }
    private fun failed(error: Exception) {
        if (error is CancellationException) throw error
        Log.e("QuickTransferData", "共享数据同步未完成", error)
        noticeMutable.value = "部分记录暂未更新，请检查服务连接后重试"
    }
}
