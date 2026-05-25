package com.example.nimittam.util

import android.content.Context
import androidx.core.content.edit

object SystemPromptStorage {
    private const val PREF_NAME = "system_prompt_prefs"
    private const val KEY_SYSTEM_PROMPT = "custom_system_prompt"

    const val DEFAULT_PROMPT = "You are a helpful, thoughtful assistant. Follow the context of the conversation carefully. Use any \"Earlier conversation notes\" provided below to remember key facts about the user. Answer accurately; if unsure, say so rather than guessing."

    fun get(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SYSTEM_PROMPT, DEFAULT_PROMPT) ?: DEFAULT_PROMPT
    }

    fun set(context: Context, prompt: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_SYSTEM_PROMPT, prompt)
        }
    }

    fun resetToDefault(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit {
            remove(KEY_SYSTEM_PROMPT)
        }
    }
}
