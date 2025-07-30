import android.content.Context
import java.io.File

object CacheUtils {

    // Deletes everything in cache **except** .xnnpack_cache files
    fun deleteCacheSelective(context: Context) {
        val cacheDir = context.cacheDir
        cacheDir?.listFiles()?.forEach { file ->
            if (!file.name.endsWith(".xnnpack_cache")) {
                deleteRecursively(file)
            }
        }
    }

    // Deletes **all** cache files
    fun deleteAllCache(context: Context) {
        val cacheDir = context.cacheDir
        deleteRecursively(cacheDir)
    }

    private fun deleteRecursively(file: File?): Boolean {
        if (file == null) return false
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                deleteRecursively(child)
            }
        }
        return file.delete()
    }
}
