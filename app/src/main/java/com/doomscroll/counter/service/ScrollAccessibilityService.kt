package com.doomscroll.counter.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.doomscroll.counter.data.ScrollRepository
import java.util.concurrent.ConcurrentHashMap

class ScrollAccessibilityService : AccessibilityService() {

    private lateinit var repository: ScrollRepository
    private val lastScrollTimes = ConcurrentHashMap<String, Long>()
    
    // Minimum 1000ms delay between distinct user scrolls on the same app package
    private val scrollThresholdMs = 1000L

    override fun onCreate() {
        super.onCreate()
        repository = ScrollRepository.getInstance(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        // 1. Process scroll events specifically
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return

        val packageName = event.packageName?.toString() ?: return

        // 2. Only count scrolls if active tracking is turned on (FGS is running)
        if (!isTrackingActive()) return

        // 3. Debounce repetitive micro-events to capture distinct physical swipes
        val currentTime = SystemClock.elapsedRealtime()
        val lastTime = lastScrollTimes[packageName] ?: 0L

        if (currentTime - lastTime >= scrollThresholdMs) {
            lastScrollTimes[packageName] = currentTime
            repository.incrementScroll(packageName)
        }
    }

    override fun onInterrupt() {
        // Required lifecycle interface callback
    }

    private fun isTrackingActive(): Boolean {
        return ScrollCounterService.isRunning
    }
}
