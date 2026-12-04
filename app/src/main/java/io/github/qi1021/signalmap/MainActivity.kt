package io.github.qi1021.signalmap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.qi1021.signalmap.ui.SignalMapApp
import io.github.qi1021.signalmap.ui.theme.SignalMapTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SignalMapTheme {
                SignalMapApp()
            }
        }
    }
}
