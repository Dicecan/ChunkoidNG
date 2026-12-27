package com.noches.chunkoidng.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.noches.chunkoidng.core.world.WorldIntakeReceiver

/**
 * 功能页挂载这个效果后，就能接收 [AppNavigationRequests.deliverHandoff] 投递到 [route] 的存档票据。
 * 票据取出即消费，重复收集不会重复导入。
 */
@Composable
fun CollectWorldHandoffs(route: String, receiver: WorldIntakeReceiver) {
    val pending by AppNavigationRequests.pendingHandoffs.collectAsState()
    val ticket = pending[route]
    LaunchedEffect(ticket?.requestId) {
        if (ticket != null) {
            AppNavigationRequests.consumeHandoff(route)
            receiver.acceptHandoff(ticket)
        }
    }
}
