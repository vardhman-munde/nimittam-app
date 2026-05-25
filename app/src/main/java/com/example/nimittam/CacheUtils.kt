package com.example.nimittam

import android.content.Context
import java.io.File

object CacheUtils {

    fun deleteCacheSelective(context: Context) {
        context.cacheDir?.listFiles()
            ?.filterNot { it.name.endsWith(".xnnpack_cache") || it.name.startsWith("img_") }
            ?.forEach(::deleteRecursively)
    }

    fun deleteAllCache(context: Context) {
        deleteRecursively(context.cacheDir)
    }

    private fun deleteRecursively(file: File?) {
        file?.takeIf { it.exists() }?.let {
            if (it.isDirectory) {
                it.listFiles()?.forEach(::deleteRecursively)
            }
            it.delete()
        }
    }
}
