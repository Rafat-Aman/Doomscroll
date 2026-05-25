package com.doomscroll.counter

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object DoomScrollState {

    private val _activeForegroundPackage = MutableStateFlow<String?>(null)
    val activeForegroundPackage: StateFlow<String?> = _activeForegroundPackage.asStateFlow()

    fun updateForegroundApp(packageName: String?) {
        _activeForegroundPackage.value = packageName
    }

    fun isTracked(packageName: String): Boolean {
        return packageName.contains("instagram") ||
               packageName.contains("musically") ||
               packageName.contains("tiktok") ||
               packageName.contains("ugc.trill") ||
               packageName.contains("youtube") ||
               packageName.contains("facebook")
    }
}
