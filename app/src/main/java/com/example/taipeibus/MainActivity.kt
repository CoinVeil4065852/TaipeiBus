package com.example.taipeibus

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.taipeibus.platform.createAndroidAppDeps

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val deps = remember(application) {
                createAndroidAppDeps(
                    application = application,
                    backendBaseUrl = BuildConfig.BACKEND_BASE_URL,
                    backendApiKey = BuildConfig.BACKEND_API_KEY,
                    appVersionName = BuildConfig.VERSION_NAME,
                )
            }

            TaipeiBusApp(
                deps = deps,
                onDarkThemeChanged = { isDarkTheme ->
                    val barStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(
                        statusBarStyle = barStyle,
                        navigationBarStyle = barStyle,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
