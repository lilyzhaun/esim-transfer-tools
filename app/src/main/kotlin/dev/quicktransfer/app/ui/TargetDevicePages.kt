// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.ui

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.quicktransfer.app.core.IdentityRules
import dev.quicktransfer.app.core.TargetDetails
import dev.quicktransfer.app.core.TargetDevice
import dev.quicktransfer.app.data.DeviceSaveConflict
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Phone
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun IdentityFields(eid: String, imei: String, onEid: (String) -> Unit, onImei: (String) -> Unit, enabled: Boolean = true) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextField(value = eid, onValueChange = { onEid(it.filterNot(Char::isWhitespace)) }, label = "目标 EID", enabled = enabled,
                singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }))
            IdentityHint("32 位数字 · ${eid.length}/32", if (eid.length >= 32) IdentityRules.eidError(eid) else null)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextField(value = imei, onValueChange = { onImei(it.filterNot(Char::isWhitespace)) }, label = "目标 IMEI", enabled = enabled,
                singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }))
            IdentityHint("目标设备的 15 位 IMEI", if (imei.length >= 15) IdentityRules.imeiError(imei) else null)
        }
    }
}

@Composable
private fun IdentityHint(hint: String, error: String?) {
    Text(error ?: hint, modifier = Modifier.padding(horizontal = 16.dp), fontSize = 13.sp, lineHeight = 19.sp,
        color = if (error == null) uiColors().secondary else MiuixTheme.colorScheme.error)
}

@Composable
internal fun DevicesPage(devices: List<TargetDevice>, add: () -> Unit, edit: (String) -> Unit) {
    val active = LocalRouteActive.current
    PageFrame("设备", actions = { if (devices.isNotEmpty()) IconAction(MiuixIcons.Add, "添加目标设备", add, enabled = active) }) {
        if (devices.isEmpty()) item { EmptyState("保存你的目标设备", "填写一次 EID 和 IMEI，下一次转移时直接选择。", "添加设备", add) }
        else items(devices, key = { it.id }) { device ->
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(title = device.name, summary = "EID 尾号 ${device.eid.takeLast(6)}\nIMEI 尾号 ${device.imei.takeLast(4)}",
                    onClick = ({ edit(device.id) }).takeIf { active }, startAction = { Icon(MiuixIcons.Phone, null, Modifier.size(24.dp)) })
            }
        }
    }
}

@Composable
internal fun TargetPicker(devices: List<TargetDevice>, back: () -> Unit, add: () -> Unit, select: (TargetDevice) -> Unit) {
    PageFrame("选择目标设备", onBack = back) {
        if (devices.isEmpty()) item { EmptyState("还没有保存的设备", "添加目标设备后，可直接用于本次转移。", "添加设备", add) }
        items(devices, key = { it.id }) { device -> Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(title = device.name, summary = "EID 尾号 ${device.eid.takeLast(6)}", onClick = { select(device) })
        } }
    }
}

@Composable
internal fun DeviceEditor(device: TargetDevice?, back: () -> Unit, save: (TargetDevice, TargetDevice?) -> Unit,
    delete: () -> Unit, devices: List<TargetDevice> = emptyList()) {
    val active = LocalRouteActive.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var name by rememberSaveable(device?.id) { mutableStateOf(device?.name.orEmpty()) }
    var eid by rememberSaveable(device?.id) { mutableStateOf(device?.eid.orEmpty()) }
    var imei by rememberSaveable(device?.id) { mutableStateOf(device?.imei.orEmpty()) }
    var details by rememberSaveable(device?.id, stateSaver = TargetDetailsSaver) { mutableStateOf(device?.details ?: TargetDetails()) }
    var expanded by rememberSaveable(device?.id) { mutableStateOf(details.fields().values.any(String::isNotEmpty)) }
    var showDelete by remember { mutableStateOf(false) }
    var deletePending by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var conflict by remember(device?.id) { mutableStateOf<TargetDevice?>(null) }
    var confirmed by remember(device?.id) { mutableStateOf<TargetDevice?>(null) }
    val valid = IdentityRules.valid(eid, imei) && details.error() == null
    fun persist(replace: TargetDevice?) {
        saving = true
        try { save(TargetDevice(device?.id ?: java.util.UUID.randomUUID().toString(), name.ifBlank { "目标设备" }, eid, imei, details), replace) }
        catch (error: DeviceSaveConflict) {
            feedback = error.message.orEmpty()
            saving = false
        } catch (error: Exception) {
            Log.e("QuickTransferUi", "目标设备保存失败", error)
            feedback = "设备未能保存，请检查存储空间后重试；填写内容已保留"
            saving = false
        }
    }
    PageFrame(if (device == null) "添加设备" else "编辑设备", onBack = back,
        message = feedback, dismissMessage = { feedback = "" }) {
        item { TextField(name, { name = it.take(80) }, label = "设备名称", singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { IdentityFields(eid, imei, { eid = it }, { imei = it }) }
        item { InlineAction(if (expanded) "收起补充信息" else "更多设备信息", true, { expanded = !expanded }, Modifier.fillMaxWidth()) }
        if (expanded) item { TargetDetailFields(details, targetDetailLabels.keys.toList(), { details = it }) }
        else details.error()?.let { message -> item { Text(message, color = MiuixTheme.colorScheme.error, fontSize = 13.sp) } }
        item { Text("填写最终下载 eSIM 的设备身份。信息保存在本机，可随时编辑。", color = uiColors().secondary, fontSize = 14.sp, lineHeight = 21.sp) }
        item {
            if (!valid) Text(IdentityRules.eidError(eid) ?: IdentityRules.imeiError(imei) ?: details.error().orEmpty(),
                color = uiColors().secondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
            PrimaryAction(active && !saving && valid, {
                feedback = ""; keyboard?.hide(); focus.clearFocus()
                conflict = devices.firstOrNull { it.id != device?.id && it.eid == eid }
                if (conflict == null) persist(null)
            }, Modifier.fillMaxWidth()) { Text(if (saving) "正在保存…" else "保存设备") }
        }
        if (device != null) item { InlineAction("删除此设备", active && !saving, { showDelete = true }, Modifier.fillMaxWidth()) }
    }
    ConfirmationDialog(conflict != null, "这个 EID 已保存", "合并并保存", dismiss = { conflict = null },
        confirm = { confirmed = conflict; conflict = null }, afterDismiss = {
            confirmed?.let { previous -> confirmed = null; persist(previous) }
        }) {
        (conflict ?: confirmed)?.let { previous ->
            DialogText("将用本次填写的信息更新「${previous.name}」（IMEI 尾号 ${previous.imei.takeLast(4)}）。")
            if (device != null && device in devices) DialogText("「${device.name}」将合并到这台设备，已有转移记录保持不变。")
        }
    }
    ConfirmationDialog(showDelete, "删除目标设备？", "删除设备", dismiss = { showDelete = false; deletePending = false },
        confirm = { deletePending = true; showDelete = false }, afterDismiss = { if (deletePending) {
            deletePending = false
            try { delete() } catch (error: Exception) {
                Log.e("QuickTransferUi", "目标设备删除失败", error); feedback = "设备未能删除，请重试"
            }
        } }) {
        DialogText("仅移除本机保存的设备信息，已有转移记录仍然保留。")
    }
}
