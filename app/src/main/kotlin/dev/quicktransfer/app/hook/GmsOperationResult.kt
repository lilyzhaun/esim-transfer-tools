// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.hook

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/** Only these TS.43 parameters affect the host's progress and summary log. */
internal class GmsOperationResult private constructor(
    private val operation: String,
    val parameters: Map<String, String>,
) {
    // Only ManageSubscription changes the rejection flag. A missing result clears it.
    val rejection: Boolean? get() = if (operation == "ManageSubscription")
        parameters["OperationResult"]?.let { it != "1" } ?: false else null

    val pendingAccepted: Boolean get() = operation == "ManageSubscription" &&
        parameters["OperationResult"] == "1" && parameters["SubscriptionResult"] == "4"

    val pollingMinutes: Long? get() = if (operation == "AcquireConfiguration" && parameters["ServiceStatus"] == "2")
        parameters["PollingInterval"]?.toLongOrNull() ?: 1L else null

    companion object {
        private val fields = setOf("OperationResult", "SubscriptionResult", "ServiceStatus", "PollingInterval")

        fun parse(operation: String, body: String): GmsOperationResult {
            val parser = Xml.newPullParser().apply { setInput(StringReader(body)) }
            val result = mutableMapOf<String, String>()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "parm") {
                    val name = parser.getAttributeValue(null, "name")
                    if (name in fields) result[name] = parser.getAttributeValue(null, "value").orEmpty()
                }
                parser.next()
            }
            return GmsOperationResult(operation, result)
        }
    }
}
