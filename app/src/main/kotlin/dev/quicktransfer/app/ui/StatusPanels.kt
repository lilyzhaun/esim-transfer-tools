// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Info

@Composable
internal fun warningColors(): Pair<Color, Color> = if (LocalDarkTheme.current) Color(0xFF3D310F) to Color(0xFFF9E5AD)
    else Color(0xFFFAF0D9) to Color(0xFF644B19)

@Composable
internal fun StatusPanel(title: String, summary: String, action: String? = null, click: () -> Unit = {},
    enabled: Boolean = true, success: Boolean = false) {
    val dark = LocalDarkTheme.current
    val (background, ink) = when {
        !success -> warningColors()
        dark -> Color(0xFF133B2A) to Color(0xFFC0EDD2)
        else -> Color(0xFFE0F4E7) to Color(0xFF16472E)
    }
    Card(Modifier.fillMaxWidth().statusLiveRegion(), insideMargin = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                    if (success) CompletionMark(Modifier.size(22.dp), ink)
                    else Icon(MiuixIcons.Info, null, tint = ink, modifier = Modifier.size(22.dp))
                }
                Text(title, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(summary, color = uiColors().secondary, fontSize = 14.sp, lineHeight = 22.sp)
            if (action != null) InlineAction(action, enabled, click)
        }
    }
}

@Composable
internal fun EmptyState(title: String, summary: String, action: String? = null, click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(MiuixIcons.File, null, tint = uiColors().secondary, modifier = Modifier.size(40.dp))
        Text(title, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(summary, color = uiColors().secondary, fontSize = 15.sp, lineHeight = 23.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) PrimaryAction(LocalRouteActive.current, click) { Text(action) }
    }
}
