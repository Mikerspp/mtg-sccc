package com.mikerspp.mtglibrary.ui.views

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
fun rememberViewState(scope: String): ViewState {
    val context = LocalContext.current
    return remember(scope) {
        val prefs = context.getSharedPreferences("views", Context.MODE_PRIVATE)
        val store = object : KeyValueStore {
            override fun get(key: String): String? = prefs.all[key]?.toString()
            override fun put(key: String, value: String) {
                prefs.edit().putString(key, value).apply()
            }
        }
        ViewState(store, scope)
    }
}
