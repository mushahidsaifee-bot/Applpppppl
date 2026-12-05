package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.parseColor("#082F25")),
      navigationBarStyle =
        SystemBarStyle.light(
          scrim = Color.parseColor("#F8F5EC"),
          darkScrim = Color.parseColor("#082F25"),
        ),
    )
    setContent {
      MyApplicationTheme {
        MasjidWebViewScreen(modifier = Modifier.fillMaxSize())
      }
    }
  }
}
