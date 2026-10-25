package com.mikerspp.mtglibrary.ui.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.prefs.Preferences

@Composable
fun rememberViewState(scope: String): ViewState = remember(scope) {
    val prefs = Preferences.userRoot().node("mtglibrary/views")
    val store = object : KeyValueStore {
        override fun get(key: String): String? = prefs.get(key, null)
        override fun put(key: String, value: String) {
            prefs.put(key, value)
        }
    }
    ViewState(store, scope)
}
