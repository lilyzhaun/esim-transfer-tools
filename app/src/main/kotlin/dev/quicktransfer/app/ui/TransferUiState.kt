// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.ui

import dev.quicktransfer.app.core.*
import dev.quicktransfer.app.data.TaskArchiveStore

data class TransferUiState(
    val host: HostSnapshot = HostSnapshot(),
    val framework: String = "未连接 LSPosed",
    val frameworkConnected: Boolean = false,
    val scopeGranted: Boolean = false,
    val busy: Boolean = false,
    val message: String = "",
    val sources: List<SourceLine> = emptyList(),
    val mode: ExecutionMode = ExecutionMode.GMS,
    val archives: Map<String, TaskArchiveStore.Revision> = emptyMap(),
    val logModes: Set<String> = emptySet(),
    val dataRevision: Long = 0,
    val preparingTransfer: Boolean = false,
    val supportsLocalSim: Boolean = true,
    val supportsUsbReader: Boolean = false,
)

internal fun TransferUiState.withSnapshot(snapshot: HostSnapshot): TransferUiState {
    val notice = when {
        snapshot.notice.isNotBlank() && snapshot.notice != host.notice -> snapshot.notice
        snapshot.notice.isBlank() && message == host.notice -> ""
        else -> message
    }
    return copy(host = snapshot, sources = snapshot.sources, message = notice)
}

internal fun TransferUiState.supportsDetailedLog(record: TransferRecord) = record.executionMode in logModes ||
    record.executionMode == host.executionMode && host.supportsDetailedLogs
