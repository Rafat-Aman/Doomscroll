package com.doomscroll.counter.data

import android.content.Context
import android.content.SharedPreferences
import com.doomscroll.counter.utils.AppUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class ScrollStats(
    val sessionTotal: Int,
    val dailyTotal: Int,
    val sessionAppCounts: Map<String, Int>,
    val dailyAppCounts: Map<String, Int>
)

class ScrollRepository private constructor(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    // In-memory thread-safe session scroll tracking
    private val sessionAppCounts = ConcurrentHashMap<String, Int>()

    private val _scrollStats = MutableStateFlow(ScrollStats(0, 0, emptyMap(), emptyMap()))
    val scrollStats: StateFlow<ScrollStats> = _scrollStats.asStateFlow()

    init {
        loadDailyAndTriggerUpdate()
    }

    /**
     * Resets current in-memory session counts when a new tracking cycle starts.
     */
    fun startNewSession() {
        sessionAppCounts.clear()
        triggerUpdate()
    }

    /**
     * Increments scrolls for the given package name.
     */
    @Synchronized
    fun incrementScroll(packageName: String) {
        val today = AppUtils.getCurrentDateString()
        
        // 1. Update session counts
        val normalizedPackage = normalizePackageName(packageName)
        val currentSessionVal = sessionAppCounts[normalizedPackage] ?: 0
        sessionAppCounts[normalizedPackage] = currentSessionVal + 1

        // 2. Update persistent daily app count
        val dailyKey = getDailyAppKey(today, normalizedPackage)
        val currentDailyVal = prefs.getInt(dailyKey, 0)
        prefs.edit().putInt(dailyKey, currentDailyVal + 1).apply()

        // 3. Update persistent total app count
        val totalKey = getTotalAppKey(normalizedPackage)
        val currentTotalVal = prefs.getInt(totalKey, 0)
        prefs.edit().putInt(totalKey, currentTotalVal + 1).apply()

        // 4. Trigger StateFlow update
        triggerUpdate()
    }

    /**
     * Normalizes packages to bundle "Other" apps if they are not explicitly targeted social media apps.
     */
    private fun normalizePackageName(packageName: String): String {
        return when {
            packageName.contains("instagram") -> "com.instagram.android"
            packageName.contains("musically") || packageName.contains("tiktok") || packageName.contains("ugc.trill") -> "com.zhiliaoapp.musically"
            packageName.contains("youtube") -> "com.google.android.youtube"
            packageName.contains("twitter") || packageName.contains("x.android") -> "com.twitter.android"
            packageName.contains("reddit") -> "com.reddit.frontpage"
            packageName.contains("facebook") -> "com.facebook.katana"
            packageName.contains("chrome") -> "com.android.chrome"
            else -> "other"
        }
    }

    /**
     * Calculates stats from SharedPreferences and emits them to StateFlow.
     */
    private fun triggerUpdate() {
        val today = AppUtils.getCurrentDateString()
        val targetApps = listOf(
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "com.google.android.youtube",
            "com.twitter.android",
            "com.reddit.frontpage",
            "com.facebook.katana",
            "com.android.chrome",
            "other"
        )

        val dailyAppMap = mutableMapOf<String, Int>()
        var dailyTotal = 0

        for (app in targetApps) {
            val dailyVal = prefs.getInt(getDailyAppKey(today, app), 0)
            dailyAppMap[app] = dailyVal
            dailyTotal += dailyVal
        }

        var sessionTotal = 0
        val sessionAppMap = mutableMapOf<String, Int>()
        for (app in targetApps) {
            val sessionVal = sessionAppCounts[app] ?: 0
            sessionAppMap[app] = sessionVal
            sessionTotal += sessionVal
        }

        _scrollStats.value = ScrollStats(
            sessionTotal = sessionTotal,
            dailyTotal = dailyTotal,
            sessionAppCounts = sessionAppMap,
            dailyAppCounts = dailyAppMap
        )
    }

    private fun loadDailyAndTriggerUpdate() {
        triggerUpdate()
    }

    private fun getDailyAppKey(date: String, packageName: String): String = "daily_${date}_$packageName"
    private fun getTotalAppKey(packageName: String): String = "total_$packageName"

    companion object {
        private const val PREFS_NAME = "doomscroll_prefs"

        @Volatile
        private var INSTANCE: ScrollRepository? = null

        fun getInstance(context: Context): ScrollRepository {
            return INSTANCE ?: synchronized(this) {
                val instance = ScrollRepository(context)
                INSTANCE = instance
                instance
            }
        }
    }
}
