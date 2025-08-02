package com.example.nimittam.util

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

object ModelStorage {
    private const val PREF_NAME = "model_prefs"
    private const val MODELS_KEY = "saved_models"

    private fun getPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getSavedModels(context: Context): Map<String, String> =
        getPrefs(context).getStringSet(MODELS_KEY, emptySet())
            ?.mapNotNull { it.split("::").takeIf { parts -> parts.size == 2 }?.let { parts -> parts[0] to parts[1] } }
            ?.toMap()
            ?: emptyMap()

    fun saveModel(context: Context, name: String, uriString: String) {
        val updated = getSavedModels(context).toMutableMap().apply { put(name, uriString) }
        persistModels(context, updated)
    }

    fun removeModel(context: Context, name: String) {
        val updated = getSavedModels(context).toMutableMap().apply { remove(name) }
        persistModels(context, updated)
    }

    private fun persistModels(context: Context, models: Map<String, String>) {
        val set = models.map { "${it.key}::${it.value}" }.toSet()
        getPrefs(context).edit { putStringSet(MODELS_KEY, set) }
    }
}
