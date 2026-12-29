// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.hook

import android.os.Parcelable
import dev.quicktransfer.app.core.*
import org.json.JSONObject

/** TS.43 actions for a checked, still-bound sheet. The host owns the task lock and worker. */
internal fun HostJournal.handleGmsWebEvent(
    record: TransferRecord,
    event: WebSheetEvent,
    gms: GmsReflection,
    update: ((TransferRecord) -> TransferRecord) -> Unit,
    profile: () -> Any = { readProfile(record.id, gms) },
    resume: (manage: Boolean, keepOpen: Boolean) -> Unit,
): JSONObject {
    fun response(close: Boolean = false, message: String = "") = JSONObject().put("close", close).put("message", message)
    fun reject(message: String) = response(message = message).put("rejected", true)

    fun finish(): JSONObject {
        update {
            val next = if (it.phase == Phase.ISSUED) it else it.copy(phase = Phase.CANCELLED,
                message = "运营商网页已结束本次验证", canResume = false, nextPollAt = 0)
            next.withoutWebSheet()
        }
        deleteWebSheet(record.id)
        deleteCredential(record.id)
        return response(close = true)
    }

    fun continueTask(manage: Boolean, keepOpen: Boolean): JSONObject {
        // Commit the continuation and page binding together, before cleanup or worker dispatch.
        update {
            val waiting = it.copy(phase = Phase.WAITING, pendingAccepted = true, canResume = false, nextPollAt = 0,
                message = if (manage) "正在继续处理运营商请求" else "正在查询原请求的下载信息")
            if (keepOpen) waiting else waiting.withoutWebSheet()
        }
        if (!keepOpen) deleteWebSheet(record.id)
        resume(manage, keepOpen)
        return response(close = !keepOpen)
    }

    return when (event.action) {
        WebAction.ACTIVATION -> {
            if (record.activationCode.isNotEmpty() && ActivationCodes.standard(record.activationCode) != event.value)
                return reject("运营商返回了不同的激活码，请核对原任务")
            update { it.copy(phase = Phase.ISSUED, message = "已获取下载信息，请在目标设备下载安装",
                activationCode = event.value, canResume = false, nextPollAt = 0) }
            response(message = "激活码已保存，可返回任务查看")
        }
        WebAction.ADDRESS -> {
            if (record.downloadIccid.isNotEmpty() && event.iccid.isNotEmpty() && event.iccid != record.downloadIccid)
                return reject("运营商返回了不同的下载配置，请核对原任务")
            val merged = record.withWebDownloadAddress(event.value, event.iccid)
            update { merged }
            response(message = "下载服务器地址已保存")
        }
        WebAction.FINISH -> if (record.phase == Phase.ISSUED) finish()
            else continueTask(manage = event.value == "ManageSubscription", keepOpen = false)
        WebAction.DISMISS -> finish()
        WebAction.CHECK_STATUS -> if (record.phase == Phase.ISSUED) response(message = "下载信息已保存，请在目标设备上添加 eSIM")
            else continueTask(manage = false, keepOpen = true)
        WebAction.DELETE_TOKEN -> {
            val saved = profile()
            val metadata = requireNotNull(gms.field(saved, "c"))
            gms.set(metadata, "h", "")
            gms.set(metadata, "i", 0L)
            saveProfile(record.id, saved as Parcelable)
            response(message = "网页已退出鉴权，后续请求将重新验证源线路")
        }
        WebAction.SELECTION -> {
            if (record.phase == Phase.ISSUED) return response(message = "本任务已取得下载信息，请返回任务查看")
            if (event.iccid.isEmpty() && event.imei.isEmpty()) return reject("运营商没有返回所选线路")
            val saved = profile()
            val info = requireNotNull(gms.field(saved, "b"))
            val device = requireNotNull(gms.field(saved, "a"))
            if ((event.iccid.isNotEmpty() && event.iccid != gms.text(info, "a")) ||
                (event.imei.isNotEmpty() && event.imei != gms.text(device, "b"))) return reject("网页所选线路与当前任务不一致")
            continueTask(manage = true, keepOpen = false)
        }
        WebAction.DELETE_PROFILE -> response(message = "运营商要求释放源线路，当前任务已保留，请向运营商确认后续步骤")
        else -> throw IllegalArgumentException("该网页回调不适用于当前任务")
    }
}
