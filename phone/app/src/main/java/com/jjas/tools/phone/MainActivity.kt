package com.jjas.tools.phone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jjas.tools.phone.rides.RideSync
import com.jjas.tools.phone.ui.HomeScreen
import com.jjas.tools.phone.ui.theme.JJASToolsTheme

/** Companion of the watch app: bike rides from Health Connect → the watch's bike battery. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RideSync.load(this)
        // The periodic check is scheduled by the first sync that has access (RideSync.sync).
        enableEdgeToEdge()
        setContent { JJASToolsTheme { HomeScreen() } }
    }
}
