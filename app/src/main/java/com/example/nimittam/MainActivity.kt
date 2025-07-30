package com.example.nimittam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.nimittam.ui.theme.NimittamTheme


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
            // App is removed from recent tasks or background
            CacheUtils.deleteAllCache(this)
        }
    }
}
