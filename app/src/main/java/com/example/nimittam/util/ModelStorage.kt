package com.example.nimittam.util

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri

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

    fun saveModel(context: Context, uriString: String) {
        val uri = uriString.toUri()
        val name = getFileNameFromUri(context, uri)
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

    private fun getFileNameFromUri(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && it.moveToFirst()) {
                    return it.getString(nameIndex)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "unnamed.model"
    }
}
