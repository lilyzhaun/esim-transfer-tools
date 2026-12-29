// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.data

import android.content.Context
import android.util.AtomicFile
import dev.quicktransfer.app.core.TransferRecord
import dev.quicktransfer.app.core.taskIdPattern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.FilterOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** App-owned complete exports, independent of the currently selected execution host. */
class TaskArchiveStore(context: Context) {
    private val root = File(context.noBackupFilesDir, "shared-task-archives")
    private val revisions = context.getSharedPreferences("shared_task_archives", 0)
    data class Revision(val updatedAt: Long, val bytes: Long, val observed: Long, val savedAt: Long) {
        fun behind(record: TransferRecord) = updatedAt < record.updatedAt || bytes < observed
    }
    private val mutable = MutableStateFlow(revisions.all.keys.filter { taskIdPattern.matches(it) }.mapNotNull { id ->
        val savedAt = file(id).baseFile.lastModified()
        if (savedAt == 0L) null else id to Revision(revisions.getLong(id, -1), revisions.getLong("bytes:$id", 0),
            revisions.getLong("seen:$id", 0), savedAt)
    }.toMap())
    internal val versions = mutable.asStateFlow()
    private fun file(id: String): AtomicFile {
        require(id.matches(taskIdPattern)) { "任务编号无效" }
        return AtomicFile(File(root, "$id.txt.gz"))
    }
    fun contains(id: String) = id in mutable.value
    fun needsUpdate(record: TransferRecord) = mutable.value[record.id]?.behind(record) != false
    /** Remember a newer host snapshot even if the service dies before its descriptor can be copied. */
    @Synchronized fun observe(id: String, bytes: Long) {
        if (bytes <= revisions.getLong("seen:$id", 0)) return
        revisions.edit().putLong("seen:$id", bytes).apply()
        mutable.value[id]?.let { mutable.value = mutable.value + (id to it.copy(observed = bytes)) }
    }
    @Synchronized fun save(record: TransferRecord, input: InputStream, bytes: Long = 0) {
        val id = record.id
        observe(id, bytes)
        val previous = mutable.value[id]
        if (previous != null && (previous.updatedAt > record.updatedAt || previous.bytes > bytes)) return
        root.mkdirs()
        val atomic = file(record.id); val output = atomic.startWrite()
        try {
            // Keep the descriptor open for AtomicFile.finishWrite, retaining bulk writes through the wrapper.
            GZIPOutputStream(object : FilterOutputStream(output) {
                override fun write(bytes: ByteArray, off: Int, len: Int) = out.write(bytes, off, len)
                override fun close() = flush()
            }, 8192).use { input.copyTo(it) }
            atomic.finishWrite(output)
        } catch (error: Exception) { atomic.failWrite(output); throw error }
        revisions.edit().putLong(id, record.updatedAt).putLong("bytes:$id", bytes).apply()
        mutable.value = mutable.value + (id to Revision(record.updatedAt, bytes, revisions.getLong("seen:$id", 0),
            atomic.baseFile.lastModified()))
    }
    fun copyTo(id: String, output: OutputStream) {
        val snapshot = synchronized(this) {
            check(contains(id)) { "详细日志尚未同步，请连接服务后重试" }
            file(id).openRead()
        }
        snapshot.use { input -> GZIPInputStream(input, 8192).use { it.copyTo(output) } }
    }
    @Synchronized fun delete(id: String) {
        file(id).delete()
        revisions.edit().remove(id).remove("bytes:$id").remove("seen:$id").apply()
        mutable.value = mutable.value - id
    }
}
