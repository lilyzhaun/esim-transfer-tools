// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.quicktransfer.app.core.*
import dev.quicktransfer.app.R
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun TransferPage(state: TransferUiState, source: SourceLine?, records: List<TransferRecord>, targetName: String,
    eid: String, imei: String, onEid: (String) -> Unit, onImei: (String) -> Unit, connect: () -> Unit, manager: () -> Unit,
    chooseSource: () -> Unit, chooseTarget: () -> Unit, viewRecord: (String) -> Unit,
    details: TargetDetails, onDetails: (TargetDetails) -> Unit, start: () -> Unit, modes: () -> Unit = {},
    back: (() -> Unit)? = null) {
    val active = LocalRouteActive.current
    val running = records.firstOrNull { it.blocksNewTransfer }
    val editable = active && running == null && !state.busy
    val detailFields = source?.targetFields.orEmpty()
    val optionalFields = (if (details.error() != null) targetDetailLabels.keys.toList() else emptyList()) - detailFields.toSet()
    var expanded by rememberSaveable(source?.subId) { mutableStateOf(false) }
    val blocker = transferBlocker(state, source, records, eid, imei, details)
    val canSubmit = editable && blocker == null
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    PageFrame(if (back == null) "转移" else "从本机转出", onBack = back, message = state.message,
        actions = { RefreshAction("刷新连接和源线路", active && !state.busy, connect, state.busy) }) {
        item { Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(title = state.mode.title, summary = if (state.host.connected && state.host.supported) "服务已连接" else "查看连接状态",
                onClick = modes.takeIf { active && !state.busy })
        } }
        if (!state.host.connected || !state.host.supported || state.host.notice.isNotBlank()) item {
            ConnectionStatus(state, active && !state.busy, connect, manager)
        }
        if (running != null) item {
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(title = running.phase.label, summary = running.message, onClick = ({ viewRecord(running.id) }).takeIf { active },
                    startAction = { Icon(MiuixIcons.Timer, null, Modifier.size(24.dp)) })
            }
        }
        item { SectionLabel("源线路") }
        item { Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(title = source?.displayTitle ?: "选择本机 SIM",
                summary = source?.displaySummary
                    ?: if (state.host.connected) "请选择要转移的线路" else "连接服务后读取可用线路",
                onClick = chooseSource.takeIf { editable && state.host.connected }, startAction = {
                    Icon(MiuixIcons.Phone, null, Modifier.size(24.dp))
                })
        } }
        item { SectionLabel("目标设备") }
        item { Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(title = targetName.ifBlank { "选择已保存的设备" }, summary = "也可直接填写目标设备的 EID 和 IMEI", onClick = chooseTarget.takeIf { editable })
        } }
        item { IdentityFields(eid, imei, onEid, onImei, editable) }
        if (detailFields.isNotEmpty()) item { TargetDetailFields(details, detailFields, onDetails, editable) }
        if (optionalFields.isNotEmpty()) item {
            InlineAction(if (expanded) "收起更多设备信息" else "更多设备信息（可选）", editable, { expanded = !expanded }, Modifier.fillMaxWidth())
        }
        if (expanded && optionalFields.isNotEmpty()) {
            item { TargetDetailFields(details, optionalFields, onDetails, editable) }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (blocker != null) {
                    Text(blocker.message, color = uiColors().secondary, fontSize = 14.sp,
                        modifier = Modifier.statusLiveRegion())
                    when (blocker.action) {
                        SetupAction.CONNECT -> InlineAction("设置连接方式", active && !state.busy, modes, Modifier.fillMaxWidth())
                        SetupAction.SOURCE -> InlineAction("选择源线路", editable && state.host.connected, chooseSource, Modifier.fillMaxWidth())
                        SetupAction.RECORD -> InlineAction("查看未完成任务", active, { running?.let { viewRecord(it.id) } }, Modifier.fillMaxWidth())
                        SetupAction.DETAILS -> if (!expanded) InlineAction("检查设备信息", editable, { expanded = true }, Modifier.fillMaxWidth())
                        SetupAction.TARGET -> Unit
                    }
                }
                PrimaryAction(canSubmit, {
                    keyboard?.hide(); focus.clearFocus()
                    start()
                },
                    Modifier.fillMaxWidth()) {
                    Text(if (state.preparingTransfer) "正在准备转移…" else "获取转移激活码")
                }
                Text("源设备完成身份验证后发起转移。运营商可能停用源卡，激活码用于上述目标设备。",
                    color = uiColors().secondary, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
    }
}

@Composable
private fun ConnectionStatus(state: TransferUiState, enabled: Boolean, connect: () -> Unit, manager: () -> Unit) {
    val title = when {
        state.host.connected -> "服务暂不可用"
        state.busy -> "正在连接服务"
        else -> "准备连接模块"
    }
    val summary = when {
        state.host.notice.isNotEmpty() -> state.host.notice
        state.scopeGranted -> "已完成授权，连接服务后即可读取本机线路。"
        else -> stringResource(R.string.enable_module, stringResource(R.string.app_name))
    }
    val (label, action) = when {
        state.frameworkConnected && state.scopeGranted -> "连接服务" to connect
        else -> "打开 LSPosed" to manager
    }
    StatusPanel(title, summary, label, action, enabled)
}

@Composable
internal fun SourcePicker(sources: List<SourceLine>, selected: Int?, back: () -> Unit, carriers: () -> Unit, select: (Int) -> Unit,
    refresh: (() -> Unit)? = null, busy: Boolean = false) {
    PageFrame("选择源线路", onBack = back, actions = {
        if (refresh != null) RefreshAction("刷新 SIM 列表", !busy, refresh, busy)
    }) {
        if (sources.isEmpty()) item {
            if (busy) LoadingLine("正在读取线路", Modifier.padding(16.dp))
            else EmptyState("没有可用线路", "确认 SIM 已启用，并连接 Google Play 服务后刷新。",
                if (refresh != null) "刷新线路" else null, { refresh?.invoke() })
        }
        if (sources.isNotEmpty()) item { Card(Modifier.fillMaxWidth().selectableGroup(), insideMargin = PaddingValues(0.dp)) {
            sources.forEach { source ->
                ChoiceRow(source.displayTitle, selected == source.subId, { select(source.subId) },
                    summary = source.displaySummary, enabled = source.supported)
            }
        } }
        item { Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(title = "支持的运营商", summary = "按国家地区查看运营商", onClick = carriers)
        } }
    }
}
