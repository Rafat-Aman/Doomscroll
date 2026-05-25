package com.doomscroll.counter.service

import android.animation.ValueAnimator
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.doomscroll.counter.DoomScrollState
import com.doomscroll.counter.MainActivity
import com.doomscroll.counter.R
import com.doomscroll.counter.data.ScrollRepository
import com.doomscroll.counter.data.ScrollStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ScrollCounterService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var repository: ScrollRepository
    
    private var bubbleView: View? = null
    private var statsDialogView: View? = null

    private var bubbleParams: WindowManager.LayoutParams? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        repository = ScrollRepository.getInstance(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_TRACKING) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isRunning) {
            isRunning = true
            repository.startNewSession()
            startForegroundServiceNotification()
            createFloatingBubble()
            observeScrollStats()
            observeForegroundApp()
        }

        return START_STICKY
    }

    private fun startForegroundServiceNotification() {
        val channelId = "doomscroll_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(this, MainActivity::class.java)
        val openAppPendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScrollCounterService::class.java).apply {
            action = ACTION_STOP_TRACKING
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .addAction(
                R.drawable.ic_stop,
                getString(R.string.notification_action_stop),
                stopPendingIntent
            )
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun createFloatingBubble() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Log.w(TAG, "SYSTEM_ALERT_WINDOW permission not granted — cannot show bubble")
            return
        }

        bubbleView = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 80
        }

        setupBubbleTouchListener()
        // Bubble starts detached from window; showBubble() attaches it when a tracked app is active
    }

    private fun showBubble() {
        val view = bubbleView ?: return
        if (view.parent != null) return
        try {
            windowManager.addView(view, bubbleParams)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show bubble", e)
        }
    }

    private fun hideBubble() {
        dismissStatsDialog()
        val view = bubbleView ?: return
        if (view.parent == null) return
        try {
            windowManager.removeView(view)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to hide bubble", e)
        }
    }

    private fun observeForegroundApp() {
        serviceScope.launch {
            DoomScrollState.activeForegroundPackage.collectLatest { pkg ->
                if (pkg != null) showBubble() else hideBubble()
            }
        }
    }

    private fun setupBubbleTouchListener() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        try { windowManager.updateViewLayout(view, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        toggleStatsDialog()
                    } else {
                        snapBubbleToEdge()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapBubbleToEdge() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val bubbleWidth = view.width
        val middleX = screenWidth / 2
        val targetX = if (params.x + bubbleWidth / 2 < middleX) 0 else screenWidth - bubbleWidth

        val animator = ValueAnimator.ofInt(params.x, targetX)
        animator.duration = 200
        animator.addUpdateListener { animation ->
            params.x = animation.animatedValue as Int
            if (view.parent != null) {
                windowManager.updateViewLayout(view, params)
            }
        }
        animator.start()
    }

    private fun toggleStatsDialog() {
        if (statsDialogView != null) {
            dismissStatsDialog()
        } else {
            showStatsDialog()
        }
    }

    private fun showStatsDialog() {
        if (statsDialogView != null) return

        statsDialogView = LayoutInflater.from(this).inflate(R.layout.layout_stats_dialog, null)
        val dialog = statsDialogView ?: return

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val dialogParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        // Configure dialog Close Trigger
        dialog.findViewById<ImageView>(R.id.btn_close_dialog).setOnClickListener {
            dismissStatsDialog()
        }

        dialog.findViewById<Button>(R.id.btn_open_dashboard).setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(intent)
            dismissStatsDialog()
        }

        // Click outside support
        dialog.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                dismissStatsDialog()
                true
            } else {
                false
            }
        }

        windowManager.addView(dialog, dialogParams)
        
        // Populate stats count in newly drawn UI
        updateStatsDialogUI(repository.scrollStats.value)
    }

    private fun dismissStatsDialog() {
        val dialog = statsDialogView ?: return
        if (dialog.parent != null) {
            windowManager.removeView(dialog)
        }
        statsDialogView = null
    }

    private fun observeScrollStats() {
        serviceScope.launch {
            repository.scrollStats.collectLatest { stats ->
                updateBubbleBadge(stats.sessionTotal)
                if (statsDialogView != null) {
                    updateStatsDialogUI(stats)
                }
            }
        }
    }

    private fun updateBubbleBadge(sessionCount: Int) {
        val view = bubbleView ?: return
        view.findViewById<TextView>(R.id.txt_scroll_count).text = sessionCount.toString()
    }

    private fun updateStatsDialogUI(stats: ScrollStats) {
        val dialog = statsDialogView ?: return

        dialog.findViewById<TextView>(R.id.txt_dialog_total_value).text = stats.sessionTotal.toString()
        dialog.findViewById<TextView>(R.id.val_instagram).text = (stats.sessionAppCounts["com.instagram.android"] ?: 0).toString()
        dialog.findViewById<TextView>(R.id.val_tiktok).text = (stats.sessionAppCounts["com.zhiliaoapp.musically"] ?: 0).toString()
        dialog.findViewById<TextView>(R.id.val_youtube).text = (stats.sessionAppCounts["com.google.android.youtube"] ?: 0).toString()
        
        val totalAppsVal = stats.sessionTotal
        val instaVal = stats.sessionAppCounts["com.instagram.android"] ?: 0
        val tikVal = stats.sessionAppCounts["com.zhiliaoapp.musically"] ?: 0
        val ytVal = stats.sessionAppCounts["com.google.android.youtube"] ?: 0
        val otherVal = totalAppsVal - (instaVal + tikVal + ytVal)
        
        dialog.findViewById<TextView>(R.id.val_other).text = if (otherVal >= 0) otherVal.toString() else "0"
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        serviceScope.cancel()

        dismissStatsDialog()

        bubbleView?.let {
            if (it.parent != null) {
                windowManager.removeView(it)
            }
        }
        bubbleView = null
    }

    companion object {
        private const val TAG = "ScrollCounterService"
        const val NOTIFICATION_ID = 88123
        const val ACTION_STOP_TRACKING = "com.doomscroll.counter.ACTION_STOP_TRACKING"

        @Volatile
        var isRunning = false
            private set
    }
}
