// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.quicktransfer.app.core.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun HistoryPage(records: List<TransferRecord>, delete: (String) -> String = { "" },
    sync: (() -> Unit)? = null, syncing: Boolean = false, select: (String) -> Unit) {
    val active = LocalRouteActive.current
    var query by rememberSaveable { mutableStateOf("") }
    var successfulOnly by rememberSaveable { mutableStateOf(false) }
    var deletionId by remember { mutableStateOf<String?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    var deletePending by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    val deleting = records.firstOrNull { it.id == deletionId }
    val visible = remember(records, query, successfulOnly) {
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        records.filter { record ->
            (!successfulOnly || record.phase == Phase.ISSUED) && terms.all { term ->
                listOf(record.source.displayTitle, record.target.name, record.target.eid, record.target.imei,
                    record.id, record.statusTitle, dateText(record.createdAt), record.source.backend,
                    ExecutionMode.parse(record.executionMode).title).any { it.contains(term, ignoreCase = true) }
            }
        }
    }
    val operationMessage = LocalOperationMessage.current
    val dismissOperation = LocalDismissOperationMessage.current
    PageFrame("记录", message = operationMessage.ifEmpty { feedback },
        dismissMessage = { feedback = ""; dismissOperation() }, actions = {
        if (sync != null) RefreshAction("同步记录和日志", active && !syncing, sync, syncing)
    }) {
        if (records.isEmpty()) item { EmptyState("还没有转移记录", "开始转移后，进度和激活码会保存在这里。") }
        else {
            item { TextField(query, { query = it }, label = "搜索运营商、设备或身份尾号", singleLine = true,
                enabled = active, modifier = Modifier.fillMaxWidth()) }
            item { Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                SwitchPreference(title = "仅显示成功记录", checked = successfulOnly,
                    onCheckedChange = { successfulOnly = it }, enabled = active)
            } }
            item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${visible.size} 条记录", Modifier.weight(1f).padding(start = 16.dp), color = uiColors().secondary, fontSize = 14.sp)
                if (query.isNotEmpty() || successfulOnly) InlineAction("清除筛选", active, { query = ""; successfulOnly = false })
            } }
            if (visible.isEmpty()) item { EmptyState("没有匹配的记录", "试试其他关键词，或清除筛选。") }
            items(visible, key = { it.id }) { record -> Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        BasicComponent(title = record.source.displayTitle,
                            summary = "${record.target.name} · ${dateText(record.createdAt)}\n${record.statusTitle}" +
                                if (record.canDeleteFromHistory) "" else "\n任务结束后可删除",
                            onClick = ({ select(record.id) }).takeIf { active })
                    }
                    IconAction(MiuixIcons.Delete, "删除记录", { deletionId = record.id; showDelete = true },
                        Modifier, enabled = active && record.canDeleteFromHistory,
                        tint = uiColors().secondary)
                }
            } }
        }
    }
    ConfirmationDialog(showDelete, "删除这条记录？", "确认删除", dismiss = { showDelete = false; deletePending = false },
        confirm = { deletePending = true; showDelete = false }, enabled = active && deleting?.canDeleteFromHistory == true,
        afterDismiss = {
            if (deletePending) {
                deletePending = false
                deletionId?.let { dismissOperation(); feedback = delete(it).ifEmpty { "记录已删除" } }
            }
            deletionId = null
        }) {
        deleting?.let { DialogText("${it.source.displayTitle} → ${it.target.name}\n${dateText(it.createdAt)}", uiColors().secondary) }
        DialogText("仅删除本机记录，不会撤销运营商申请。")
    }
}

internal fun dateText(time: Long): String = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
