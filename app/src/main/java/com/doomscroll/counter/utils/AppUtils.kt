package com.doomscroll.counter.utils

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppUtils {

    /**
     * Bulletproof check to verify if the specified accessibility service is currently active.
     */
    fun isAccessibilityServiceEnabled(context: Context, serviceClass: Class<out AccessibilityService>): Boolean {
        val expectedComponentName = ComponentName(context, serviceClass)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        
        val colonSplitter = TextUtils.SimpleStringSplitter(':')
        colonSplitter.setString(enabledServices)
        while (colonSplitter.hasNext()) {
            val componentNameString = colonSplitter.next()
            val enabledService = ComponentName.unflattenFromString(componentNameString)
            if (enabledService != null && enabledService == expectedComponentName) {
                return true
            }
        }
        return false
    }

    /**
     * Checks if Draw Over Other Apps overlay permission is granted.
     */
    fun canDrawOverlays(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    /**
     * Resolves app package names to clean human-readable names.
     */
    fun getAppNameFromPackage(packageName: String): String {
        return when {
            packageName.contains("instagram") -> "Instagram"
            packageName.contains("musically") || packageName.contains("tiktok") || packageName.contains("ugc.trill") -> "TikTok"
            packageName.contains("youtube") -> "YouTube"
            packageName.contains("twitter") || packageName.contains("x.android") -> "X (Twitter)"
            packageName.contains("reddit") -> "Reddit"
            packageName.contains("facebook") -> "Facebook"
            packageName.contains("chrome") -> "Google Chrome"
            else -> "Other Apps"
        }
    }

    /**
     * Utility method to retrieve standard date string for daily persistence queries.
     */
    fun getCurrentDateString(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }
}
