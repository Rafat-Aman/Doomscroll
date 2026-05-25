package com.doomscroll.counter

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.doomscroll.counter.data.ScrollRepository
import com.doomscroll.counter.data.ScrollStats
import com.doomscroll.counter.service.ScrollAccessibilityService
import com.doomscroll.counter.service.ScrollCounterService
import com.doomscroll.counter.utils.AppUtils
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var repository: ScrollRepository
    
    // UI Elements
    private lateinit var txtTodayCount: TextView
    private lateinit var txtTodayStatus: TextView
    private lateinit var btnToggleTracking: Button
    
    private lateinit var btnGrantOverlay: Button
    private lateinit var btnGrantAccessibility: Button
    
    private lateinit var valInstDaily: TextView
    private lateinit var valTikDaily: TextView
    private lateinit var valYtDaily: TextView
    private lateinit var valOthDaily: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repository = ScrollRepository.getInstance(applicationContext)

        initViews()
        setupClickListeners()
        observeStats()
        
        // Guide Android 13+ users to toggle notifications on startup
        requestNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUIState()
        updateTrackingButtonUI()
    }

    private fun initViews() {
        txtTodayCount = findViewById(R.id.txt_dashboard_today_count)
        txtTodayStatus = findViewById(R.id.txt_dashboard_today_status)
        btnToggleTracking = findViewById(R.id.btn_toggle_tracking)
        
        btnGrantOverlay = findViewById(R.id.btn_grant_overlay)
        btnGrantAccessibility = findViewById(R.id.btn_grant_accessibility)
        
        valInstDaily = findViewById(R.id.val_inst_daily)
        valTikDaily = findViewById(R.id.val_tik_daily)
        valYtDaily = findViewById(R.id.val_yt_daily)
        valOthDaily = findViewById(R.id.val_oth_daily)
    }

    private fun setupClickListeners() {
        btnGrantOverlay.setOnClickListener {
            if (!AppUtils.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Overlay permission already granted!", Toast.LENGTH_SHORT).show()
            }
        }

        btnGrantAccessibility.setOnClickListener {
            if (!AppUtils.isAccessibilityServiceEnabled(this, ScrollAccessibilityService::class.java)) {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                startActivity(intent)
            } else {
                Toast.makeText(this, "Accessibility Service already active!", Toast.LENGTH_SHORT).show()
            }
        }

        btnToggleTracking.setOnClickListener {
            handleTrackingToggle()
        }
    }

    private fun handleTrackingToggle() {
        // 1. Verify overlay permission is active before launching floating elements
        if (!AppUtils.canDrawOverlays(this)) {
            Toast.makeText(this, "Please enable Overlay permission first!", Toast.LENGTH_LONG).show()
            return
        }

        // 2. Alert user if the accessibility service is off to guide correct setup
        val isAccessEnabled = AppUtils.isAccessibilityServiceEnabled(this, ScrollAccessibilityService::class.java)
        if (!isAccessEnabled && !ScrollCounterService.isRunning) {
            Toast.makeText(
                this,
                "Warning: Accessibility Service is not active. Scroll detection will not register.",
                Toast.LENGTH_LONG
            ).show()
        }

        val serviceIntent = Intent(this, ScrollCounterService::class.java)
        if (ScrollCounterService.isRunning) {
            // Stop service
            stopService(serviceIntent)
            Toast.makeText(this, "Scroll tracking paused.", Toast.LENGTH_SHORT).show()
        } else {
            // Start service
            ContextCompat.startForegroundService(this, serviceIntent)
            Toast.makeText(this, "Scroll tracking active.", Toast.LENGTH_SHORT).show()
        }

        // Post visual refresh call with small delay to let service state settle
        btnToggleTracking.postDelayed({
            updateTrackingButtonUI()
        }, 150)
    }

    private fun updatePermissionUIState() {
        val hasOverlay = AppUtils.canDrawOverlays(this)
        if (hasOverlay) {
            btnGrantOverlay.text = "ACTIVE"
            btnGrantOverlay.setBackgroundColor(ContextCompat.getColor(this, R.color.success))
            btnGrantOverlay.isEnabled = false
        } else {
            btnGrantOverlay.text = "ENABLE"
            btnGrantOverlay.setBackgroundColor(ContextCompat.getColor(this, R.color.primary))
            btnGrantOverlay.isEnabled = true
        }

        val hasAccessibility = AppUtils.isAccessibilityServiceEnabled(this, ScrollAccessibilityService::class.java)
        if (hasAccessibility) {
            btnGrantAccessibility.text = "ACTIVE"
            btnGrantAccessibility.setBackgroundColor(ContextCompat.getColor(this, R.color.success))
            btnGrantAccessibility.isEnabled = false
        } else {
            btnGrantAccessibility.text = "ENABLE"
            btnGrantAccessibility.setBackgroundColor(ContextCompat.getColor(this, R.color.primary))
            btnGrantAccessibility.isEnabled = true
        }
    }

    private fun updateTrackingButtonUI() {
        val isServiceRunning = ScrollCounterService.isRunning
        if (isServiceRunning) {
            btnToggleTracking.text = "STOP TRACKING"
            btnToggleTracking.setBackgroundColor(ContextCompat.getColor(this, R.color.error))
            btnToggleTracking.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_stop, 0, 0, 0)
            txtTodayStatus.text = "Background counter bubble is visible"
        } else {
            btnToggleTracking.text = "START TRACKING"
            btnToggleTracking.setBackgroundColor(ContextCompat.getColor(this, R.color.success))
            btnToggleTracking.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_play, 0, 0, 0)
            txtTodayStatus.text = "Mindful scrolling paused"
        }
    }

    private fun observeStats() {
        lifecycleScope.launch {
            repository.scrollStats.collectLatest { stats ->
                updateStatsUI(stats)
            }
        }
    }

    private fun updateStatsUI(stats: ScrollStats) {
        txtTodayCount.text = stats.dailyTotal.toString()

        valInstDaily.text = getString(R.string.app_name_scroll_format, stats.dailyAppCounts["com.instagram.android"] ?: 0)
        valTikDaily.text = getString(R.string.app_name_scroll_format, stats.dailyAppCounts["com.zhiliaoapp.musically"] ?: 0)
        valYtDaily.text = getString(R.string.app_name_scroll_format, stats.dailyAppCounts["com.google.android.youtube"] ?: 0)
        
        val totalDaily = stats.dailyTotal
        val instVal = stats.dailyAppCounts["com.instagram.android"] ?: 0
        val tikVal = stats.dailyAppCounts["com.zhiliaoapp.musically"] ?: 0
        val ytVal = stats.dailyAppCounts["com.google.android.youtube"] ?: 0
        val otherVal = totalDaily - (instVal + tikVal + ytVal)
        
        valOthDaily.text = getString(R.string.app_name_scroll_format, if (otherVal >= 0) otherVal else 0)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }
}
