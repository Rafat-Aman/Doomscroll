package com.doomscroll.counter.service

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.doomscroll.counter.DoomScrollState
import com.doomscroll.counter.data.ScrollRepository
import java.util.concurrent.ConcurrentHashMap

class ScrollAccessibilityService : AccessibilityService() {

    private lateinit var repository: ScrollRepository
    private val lastScrollTimes = ConcurrentHashMap<String, Long>()

    // Minimum ms between counted scrolls per app to avoid counting micro-events as multiple swipes
    private val scrollThresholdMs = 1000L

    override fun onCreate() {
        super.onCreate()
        repository = ScrollRepository.getInstance(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowChange(event)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> handleScrollEvent(event)
        }
    }

    private fun handleWindowChange(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        val className = event.className?.toString() ?: ""

        if (DoomScrollState.isTracked(pkg)) {
            DoomScrollState.updateForegroundApp(pkg)
            return
        }

        // Only hide the bubble when a *real* app's Activity comes to the foreground.
        // System overlays (nav bar, keyboard, status bar) fire window state events too but
        // are not Activity classes — ignoring them prevents the bubble from flickering off.
        val isSystemPkg = pkg == "android" ||
                          pkg.startsWith("com.android.systemui") ||
                          pkg.contains("inputmethod") ||
                          pkg.contains("keyboard")
        if (!isSystemPkg && className.endsWith("Activity")) {
            DoomScrollState.updateForegroundApp(null)
        }
    }

    private fun handleScrollEvent(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString() ?: return
        if (!DoomScrollState.isTracked(packageName)) return
        if (!ScrollCounterService.isRunning) return
        if (!isVerticalScroll(event)) return

        val currentTime = SystemClock.elapsedRealtime()
        val lastTime = lastScrollTimes[packageName] ?: 0L
        if (currentTime - lastTime >= scrollThresholdMs) {
            lastScrollTimes[packageName] = currentTime
            repository.incrementScroll(packageName)
        }
    }

    private fun isVerticalScroll(event: AccessibilityEvent): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // API 28+: direct delta — vertical if Y moved more than X
            val dy = event.scrollDeltaY
            val dx = event.scrollDeltaX
            dy != 0 && Math.abs(dy) >= Math.abs(dx)
        } else {
            // Fallback: if there's no horizontal scroll range, it must be a vertical container
            event.maxScrollX <= 0
        }
    }

    override fun onInterrupt() {}
}
