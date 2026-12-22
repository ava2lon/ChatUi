package com.ava2lon.tapchat.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.weight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.ui.StatusUpdatesScreen
import com.ava2lon.tapchat.ui.components.TapChatAppBar

@Composable
fun UpdatesScreen(accountId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val client = remember { SupabaseClientProvider.get() }
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(title = "Updates", subtitle = "Status updates from your contacts")
        StatusUpdatesScreen(
            client = client,
            accountId = accountId,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            onMessage = { message ->
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        )
    }
}
