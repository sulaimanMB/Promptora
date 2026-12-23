package com.subelixcore.promptora.ui

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import com.subelixcore.promptora.data.PromptoraPrefs
import com.subelixcore.promptora.databinding.ActivityFullscreenPlayerBinding

class FullScreenPlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFullscreenPlayerBinding
    private lateinit var prefs: PromptoraPrefs
    private val handler = Handler(Looper.getMainLooper())

    private var isScrolling = false
    private var currentSpeed = 8
    private var countdownRemaining = 0

    // Sub-pixel accumulator for smooth, delta-time scrolling
    private var scrollAccumulator = 0f
    private var lastFrameNanos = 0L

    private val scrollRunnable = object : Runnable {
        override fun run() {
            if (!isScrolling) return

            val nowNanos = System.nanoTime()
            if (lastFrameNanos == 0L) lastFrameNanos = nowNanos
            val deltaSeconds = ((nowNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastFrameNanos = nowNanos

            // Each speed tick = 10 dp/sec (consistent across screen densities & refresh rates)
            val pxPerSec = currentSpeed * 10f * resources.displayMetrics.density
            scrollAccumulator += pxPerSec * deltaSeconds
            val stepPx = scrollAccumulator.toInt()
            if (stepPx > 0) {
                scrollAccumulator -= stepPx
                binding.scrollView.scrollBy(0, stepPx)
            }

            updateRemainingTime(pxPerSec)

            val child = binding.scrollView.getChildAt(0)
            if (child != null) {
                val bottom = child.height - binding.scrollView.height
                if (binding.scrollView.scrollY >= bottom && bottom > 0) {
                    if (prefs.loopText) {
                        binding.scrollView.scrollTo(0, 0)
                        scrollAccumulator = 0f
                    } else {
                        isScrolling = false
                        binding.btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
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
                binding.tvCountdown.visibility = View.VISIBLE
                binding.tvCountdown.text = countdownRemaining.toString()
                countdownRemaining--
                handler.postDelayed(this, 1000L)
            } else {
                binding.tvCountdown.visibility = View.GONE
                startScrolling()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFullscreenPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PromptoraPrefs(this)
        applyOrientation()
        applyPrefs()

        val text = intent.getStringExtra("SCRIPT_TEXT").orEmpty()
        binding.tvScript.text = text

        binding.btnClose.setOnClickListener { finish() }
        binding.btnPlayPause.setOnClickListener { togglePlayPause() }

        if (prefs.tapToPlay) {
            binding.tvScript.setOnClickListener { togglePlayPause() }
        }

        currentSpeed = prefs.speed
        binding.seekSpeed.progress = currentSpeed
        binding.tvSpeedValue.text = currentSpeed.toString()
        binding.seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                currentSpeed = progress.coerceAtLeast(1)
                binding.tvSpeedValue.text = currentSpeed.toString()
                if (fromUser) prefs.speed = currentSpeed
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        countdownRemaining = prefs.delaySeconds
        if (countdownRemaining > 0) {
            handler.post(countdownRunnable)
        } else {
            startScrolling()
        }
    }

    private fun applyOrientation() {
        requestedOrientation = when (prefs.orientationMode) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            3 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            4 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun applyPrefs() {
        binding.rootFullScreen.setBackgroundColor(prefs.bgColor)
        binding.tvScript.setTextColor(prefs.textColor)
        binding.tvScript.textSize = prefs.fontSize.toFloat()
        binding.tvScript.setLineSpacing(0f, prefs.lineSpacing)
        binding.tvScript.gravity = if (prefs.centerText) Gravity.CENTER_HORIZONTAL else Gravity.START

        val marginPx = (resources.displayMetrics.widthPixels * (prefs.marginPercent / 100f)).toInt()
        binding.tvScript.setPadding(
            marginPx.coerceAtLeast(16),
            binding.tvScript.paddingTop,
            marginPx.coerceAtLeast(16),
            binding.tvScript.paddingBottom
        )

        if (prefs.mirrored) {
            if (prefs.mirrorVertically) {
                binding.tvScript.scaleY = -1f
                binding.tvScript.scaleX = 1f
            } else {
                binding.tvScript.scaleX = -1f
                binding.tvScript.scaleY = 1f
            }
        }

        binding.tvTimer.visibility = if (prefs.hideTime) View.GONE else View.VISIBLE
    }

    private fun togglePlayPause() {
        if (isScrolling) {
            isScrolling = false
            handler.removeCallbacks(scrollRunnable)
            binding.btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
        } else {
            startScrolling()
        }
    }

    private fun startScrolling() {
        isScrolling = true
        lastFrameNanos = 0L
        scrollAccumulator = 0f
        binding.btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
        handler.removeCallbacks(scrollRunnable)
        handler.post(scrollRunnable)
    }

    private fun updateRemainingTime(pxPerSec: Float) {
        if (prefs.hideTime || pxPerSec <= 0f) return
        val child = binding.scrollView.getChildAt(0) ?: return
        val remainingPx = (child.height - binding.scrollView.height - binding.scrollView.scrollY)
            .coerceAtLeast(0)
        val secs = (remainingPx / pxPerSec).toInt()
        binding.tvTimer.text = String.format("%02d:%02d", secs / 60, secs % 60)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
