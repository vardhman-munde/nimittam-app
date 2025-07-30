package com.example.nimittam.util

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

object ModelStorage {
    private const val PREF_NAME = "model_prefs"
    private const val MODELS_KEY = "saved_models"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    fun getSavedModels(context: Context): Map<String, String> {
        return getPrefs(context).getStringSet(MODELS_KEY, emptySet())
            ?.mapNotNull {
                val parts = it.split("::")
                if (parts.size == 2) Pair(parts[0], parts[1]) else null
            }
            ?.toMap()
            ?: emptyMap()
    }

    fun saveModel(context: Context, name: String, uriString: String) {
        val current = getSavedModels(context).toMutableMap()
        current[name] = uriString
        val set = current.map { "${it.key}::${it.value}" }.toSet()
        getPrefs(context).edit { putStringSet(MODELS_KEY, set) }
    }

    fun removeModel(context: Context, name: String) {
        val current = getSavedModels(context).toMutableMap()
        current.remove(name)
        val set = current.map { "${it.key}::${it.value}" }.toSet()
        getPrefs(context).edit { putStringSet(MODELS_KEY, set) }
    }

    private fun <K, V> Map<K?, V?>.filterNotNullValues(): Map<K, V> {
        return this.mapNotNull { (k, v) -> if (k != null && v != null) k to v else null }.toMap()
    }
}
