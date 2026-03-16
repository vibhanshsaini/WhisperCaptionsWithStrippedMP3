package com.captioning.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.captioning.app.ui.MainScreen
import com.captioning.app.ui.theme.CaptioningAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CaptioningAppTheme {
                MainScreen()
            }
        }
    }
}
