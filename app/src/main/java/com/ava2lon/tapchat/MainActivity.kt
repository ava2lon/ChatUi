package com.ava2lon.tapchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.hilt.navigation.compose.hiltViewModel
import com.ava2lon.tapchat.core.theme.TapChatTheme
import com.ava2lon.tapchat.navigation.TapChatNavGraph
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TapChatTheme {
                TapChatNavGraph()
            }
        }
    }
}
