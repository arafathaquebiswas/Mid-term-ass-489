package com.cse489.smartlandmarks

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.cse489.smartlandmarks.ui.SmartLandmarksApp
import com.cse489.smartlandmarks.ui.theme.SmartLandmarksTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as LandmarksApp).container
        setContent {
            SmartLandmarksTheme {
                SmartLandmarksApp(container)
            }
        }
    }
}
