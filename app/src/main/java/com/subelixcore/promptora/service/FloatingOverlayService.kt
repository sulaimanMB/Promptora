package com.subelixcore.promptora.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.subelixcore.promptora.R
import com.subelixcore.promptora.data.PromptoraPrefs
import kotlin.math.abs

class FloatingOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: PromptoraPrefs
    private val handler = Handler(Looper.getMainLooper())

    private var expandedView: View? = null
    private var bubbleView: View? = null
    private lateinit var expandedParams: WindowManager.LayoutParams
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var scrollView: ScrollView? = null
    private var tvScript: TextView? = null
    private var tvTimer: TextView? = null
    private var tvCountdown: TextView? = null
    private var btnPlayPause: ImageButton? = null

    private var isScrolling = false
    private var isMirrored = false
    private var currentSpeed = 8
    private var currentFontSize = 18
    private var countdownRemaining = 0

    // Sub-pixel accumulator for smooth, delta-time scrolling
    private var scrollAccumulator = 0f
    private var lastFrameNanos = 0L

    private val scrollRunnable = object : Runnable {
        override fun run() {
            val sv = scrollView ?: return
            if (!isScrolling) return

            val nowNanos = System.nanoTime()
            if (lastFrameNanos == 0L) lastFrameNanos = nowNanos
            val deltaSeconds = ((nowNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastFrameNanos = nowNanos

            val pxPerSec = currentSpeed * 10f * resources.displayMetrics.density
            scrollAccumulator += pxPerSec * deltaSeconds
            val stepPx = scrollAccumulator.toInt()
            if (stepPx > 0) {
                scrollAccumulator -= stepPx
                sv.scrollBy(0, stepPx)
            }

            updateRemainingTime(pxPerSec)

            val child = sv.getChildAt(0)
            if (child != null) {
                val bottom = child.height - sv.height
                if (sv.scrollY >= bottom && bottom > 0) {
                    if (prefs.loopText) {
                        sv.scrollTo(0, 0)
                        scrollAccumulator = 0f
                    } else {
                        isScrolling = false
                        btnPlayPause?.setImageResource(android.R.drawable.ic_media_play)
                        return
                    }
                }
            }
            handler.postDelayed(this, 16L)
        }
    }

    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (countdownRemaining > 0) {
                tvCountdown?.visibility = View.VISIBLE
                tvCountdown?.text = countdownRemaining.toString()
                countdownRemaining--
                handler.postDelayed(this, 1000L)
            } else {
                tvCountdown?.visibility = View.GONE
                startScrolling()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = PromptoraPrefs(this)
        startForegroundNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val scriptText = intent?.getStringExtra("SCRIPT_TEXT").orEmpty()
        if (expandedView == null) {
            setupExpandedView(scriptText)
            setupBubbleView()
            windowManager.addView(expandedView, expandedParams)
            expandedView?.requestFocus()
        } else {
            tvScript?.text = scriptText
            scrollView?.scrollTo(0, 0)
            expandFromBubble()
        }

        countdownRemaining = prefs.delaySeconds
        if (countdownRemaining > 0) {
            handler.post(countdownRunnable)
        } else {
            startScrolling()
        }

        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "promptora_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Promptora Floating Teleprompter",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Promptora")
            .setContentText("Floating teleprompter is active")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        startForeground(1001, notification)
    }

    private fun overlayLayoutType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun setupExpandedView(scriptText: String) {
        val themedContext = ContextThemeWrapper(this, R.style.Theme_Promptora)
        val inflater = LayoutInflater.from(themedContext)
        val view = inflater.inflate(R.layout.overlay_teleprompter, null)
        expandedView = view

        view.isFocusableInTouchMode = true
        view.requestFocus()
        view.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                collapseToBubble()
                true
            } else {
                false
            }
        }

        val dm = resources.displayMetrics
        val defaultW = (dm.widthPixels * 0.85f).toInt()
        val defaultH = (dm.heightPixels * 0.35f).toInt()
        val w = if (prefs.floatingWidthPx > 0) prefs.floatingWidthPx else defaultW
        val h = if (prefs.floatingHeightPx > 0) prefs.floatingHeightPx else defaultH

        expandedParams = WindowManager.LayoutParams(
            w,
            h,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - w) / 2
            y = 120
        }

        view.alpha = (prefs.floatingOpacityPercent / 100f).coerceIn(0.2f, 1f)

        scrollView = view.findViewById(R.id.overlayScrollView)
        tvScript = view.findViewById(R.id.tvOverlayScript)
        tvTimer = view.findViewById(R.id.tvOverlayTimer)
        tvCountdown = view.findViewById(R.id.tvOverlayCountdown)
        btnPlayPause = view.findViewById(R.id.btnOverlayPlayPause)

        currentSpeed = prefs.speed
        currentFontSize = prefs.fontSize
        isMirrored = prefs.mirrored

        tvScript?.apply {
            text = scriptText
            textSize = currentFontSize.toFloat()
            setTextColor(prefs.textColor)
            setLineSpacing(0f, prefs.lineSpacing)
            gravity = if (prefs.centerText) Gravity.CENTER_HORIZONTAL else Gravity.START
            scaleX = if (isMirrored) -1f else 1f
            setOnClickListener { if (prefs.tapToPlay) togglePlayPause() }
        }

        tvTimer?.visibility = if (prefs.hideTime) View.GONE else View.VISIBLE

        view.findViewById<ImageButton>(R.id.btnOverlayClose).setOnClickListener { stopSelf() }
        view.findViewById<ImageButton>(R.id.btnCollapseBubble).setOnClickListener { collapseToBubble() }
        view.findViewById<ImageButton>(R.id.btnMirror).setOnClickListener {
            isMirrored = !isMirrored
            tvScript?.scaleX = if (isMirrored) -1f else 1f
        }
        btnPlayPause?.setOnClickListener { togglePlayPause() }

        val seekSpeed = view.findViewById<SeekBar>(R.id.seekOverlaySpeed)
        val tvSpeed = view.findViewById<TextView>(R.id.tvOverlaySpeed)
        val tvFont = view.findViewById<TextView>(R.id.tvOverlayFontSize)

        seekSpeed.progress = currentSpeed
        tvSpeed.text = currentSpeed.toString()
        seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                currentSpeed = progress.coerceAtLeast(1)
                tvSpeed.text = currentSpeed.toString()
                if (fromUser) prefs.speed = currentSpeed
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        tvFont.text = "TT $currentFontSize"
        tvFont.setOnClickListener {
            currentFontSize = if (currentFontSize >= 32) 14 else currentFontSize + 2
            tvScript?.textSize = currentFontSize.toFloat()
            tvFont.text = "TT $currentFontSize"
            prefs.fontSize = currentFontSize
        }

        val topBar = view.findViewById<View>(R.id.overlayTopBar)
        topBar.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = expandedParams.x
                        startY = expandedParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        expandedParams.x = startX + (event.rawX - touchX).toInt()
                        expandedParams.y = startY + (event.rawY - touchY).toInt()
                        windowManager.updateViewLayout(expandedView, expandedParams)
                        return true
                    }
                }
                return false
            }
        })

        val resizeHandle = view.findViewById<View>(R.id.btnResizeHandle)
        resizeHandle.setOnTouchListener(object : View.OnTouchListener {
            private var startW = 0
            private var startH = 0
            private var touchX = 0f
            private var touchY = 0f
            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startW = expandedParams.width
                        startH = expandedParams.height
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        expandedParams.width = (startW + (event.rawX - touchX).toInt()).coerceAtLeast(360)
                        expandedParams.height = (startH + (event.rawY - touchY).toInt()).coerceAtLeast(240)
                        prefs.floatingWidthPx = expandedParams.width
                        prefs.floatingHeightPx = expandedParams.height
                        windowManager.updateViewLayout(expandedView, expandedParams)
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun setupBubbleView() {
        val themedContext = ContextThemeWrapper(this, R.style.Theme_Promptora)
        val view = LayoutInflater.from(themedContext).inflate(R.layout.overlay_bubble, null)
        bubbleView = view

        val dm = resources.displayMetrics
        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - 180
            y = dm.heightPixels / 3
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = bubbleParams.x
                        startY = bubbleParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        bubbleParams.x = startX + dx
                        bubbleParams.y = startY + dy
                        windowManager.updateViewLayout(bubbleView, bubbleParams)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            expandFromBubble()
                        } else if (bubbleParams.y > dm.heightPixels - 240) {
                            stopSelf()
                        } else {
                            bubbleParams.x = if (bubbleParams.x < dm.widthPixels / 2) 0 else dm.widthPixels - 150
                            windowManager.updateViewLayout(bubbleView, bubbleParams)
                        }
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun collapseToBubble() {
        isScrolling = false
        handler.removeCallbacks(scrollRunnable)
        expandedView?.let { if (it.isAttachedToWindow) windowManager.removeView(it) }
        bubbleView?.let { if (!it.isAttachedToWindow) windowManager.addView(it, bubbleParams) }
    }

    private fun expandFromBubble() {
        bubbleView?.let { if (it.isAttachedToWindow) windowManager.removeView(it) }
        expandedView?.let {
            if (!it.isAttachedToWindow) windowManager.addView(it, expandedParams)
            it.requestFocus()
        }
    }

    private fun togglePlayPause() {
        if (isScrolling) {
            isScrolling = false
            handler.removeCallbacks(scrollRunnable)
            btnPlayPause?.setImageResource(android.R.drawable.ic_media_play)
        } else {
            startScrolling()
        }
    }

    private fun startScrolling() {
        isScrolling = true
        lastFrameNanos = 0L
        scrollAccumulator = 0f
        btnPlayPause?.setImageResource(android.R.drawable.ic_media_pause)
        handler.removeCallbacks(scrollRunnable)
        handler.post(scrollRunnable)
    }

    private fun updateRemainingTime(pxPerSec: Float) {
        if (prefs.hideTime || pxPerSec <= 0f) return
        val sv = scrollView ?: return
        val child = sv.getChildAt(0) ?: return
        val remainingPx = (child.height - sv.height - sv.scrollY).coerceAtLeast(0)
        val secs = (remainingPx / pxPerSec).toInt()
        tvTimer?.text = String.format("%02d:%02d", secs / 60, secs % 60)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        expandedView?.let { if (it.isAttachedToWindow) windowManager.removeView(it) }
        bubbleView?.let { if (it.isAttachedToWindow) windowManager.removeView(it) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
