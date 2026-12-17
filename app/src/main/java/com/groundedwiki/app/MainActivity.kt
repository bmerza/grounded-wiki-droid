package com.groundedwiki.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.groundedwiki.app.data.ChatStore
import com.groundedwiki.app.ondevice.OnDeviceZimEngine
import com.groundedwiki.app.ui.GroundedWikiApp
import com.groundedwiki.app.ui.theme.GroundedWikiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = AppSettings(applicationContext)
        val chatStore = ChatStore(applicationContext)
        val onDevice = OnDeviceZimEngine(applicationContext)
        setContent {
            GroundedWikiTheme {
                GroundedWikiApp(settings = settings, chatStore = chatStore, onDevice = onDevice)
            }
        }
    }
}
