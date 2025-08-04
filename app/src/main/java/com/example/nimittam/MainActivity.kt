package com.example.nimittam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import com.example.nimittam.ui.theme.NimittamTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Enable edge-to-edge display across all Android versions
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            )
        )

        super.onCreate(savedInstanceState)

        // Disable default system window insets so Compose can handle them
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContent {
            NimittamTheme {
                NimittamApp()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        CacheUtils.deleteCacheSelective(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == TRIM_MEMORY_UI_HIDDEN) {
            CacheUtils.deleteAllCache(this)
        }
    }
}
