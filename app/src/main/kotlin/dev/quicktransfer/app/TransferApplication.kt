// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app

import android.app.Application
import dev.quicktransfer.app.data.LocalStore
import dev.quicktransfer.app.core.UNKNOWN_TASK_STATE
import dev.quicktransfer.app.data.SharedUserData
import dev.quicktransfer.app.data.TaskLogStore
import dev.quicktransfer.app.ipc.HostRegistry
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import dev.quicktransfer.app.local.UsbSimReader

class TransferApplication : Application(), XposedServiceHelper.OnServiceListener {
    val library by lazy { LocalStore(this) }
    val sharedData by lazy { SharedUserData(this, library, TaskLogStore(this)) }
    // Include snapshots that have arrived but have not reached the background history merger yet.
    internal fun hasPendingTransfer(): Boolean = library.records.value.any { it.blocksNewTransfer } ||
        HostRegistry.snapshots.value.values.any { host -> host.records.any { it.blocksNewTransfer } }
    internal fun checkNewTransfer() {
        sharedData.checkHistory()
        check(HostRegistry.snapshots.value.values.none { it.historyIncomplete }) { UNKNOWN_TASK_STATE }
        check(!hasPendingTransfer()) { "已有转移任务等待结果，请先处理原任务" }
    }
    internal val usbReader by lazy { UsbSimReader(this) }

    companion object {
        private val mutable = MutableStateFlow<XposedService?>(null)
        val framework = mutable.asStateFlow()
    }
    override fun onCreate() {
        super.onCreate()
        sharedData.start(); XposedServiceHelper.registerListener(this)
    }
    override fun onServiceBind(service: XposedService) { mutable.value = service }
    override fun onServiceDied(service: XposedService) { if (mutable.value === service) mutable.value = null }
}
