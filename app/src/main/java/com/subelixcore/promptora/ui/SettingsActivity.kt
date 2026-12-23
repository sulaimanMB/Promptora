package com.subelixcore.promptora.ui

import android.os.Bundle
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.subelixcore.promptora.data.PromptoraPrefs
import com.subelixcore.promptora.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PromptoraPrefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PromptoraPrefs(this)
        bindValues()

        binding.btnBack.setOnClickListener { finish() }

        binding.seekSpeed.setOnSeekBarChangeListener(simpleSeek { v ->
            val speed = v.coerceAtLeast(1)
            prefs.speed = speed
            binding.tvSpeedLabel.text = "Speed: $speed"
        })

        binding.seekFontSize.setOnSeekBarChangeListener(simpleSeek { v ->
            val size = v.coerceAtLeast(10)
            prefs.fontSize = size
            binding.tvFontSizeLabel.text = "Font size: $size"
        })

        binding.seekDelay.setOnSeekBarChangeListener(simpleSeek { v ->
            prefs.delaySeconds = v
            binding.tvDelayLabel.text = "Delay: $v Secs"
        })

        binding.seekOpacity.setOnSeekBarChangeListener(simpleSeek { v ->
            val op = v.coerceAtLeast(20)
            prefs.floatingOpacityPercent = op
            binding.tvOpacityLabel.text = "Opacity: $op%"
        })

        binding.cbMirrored.setOnCheckedChangeListener { _, isChecked -> prefs.mirrored = isChecked }
        binding.cbMirrorVertically.setOnCheckedChangeListener { _, isChecked -> prefs.mirrorVertically = isChecked }
        binding.cbCenter.setOnCheckedChangeListener { _, isChecked -> prefs.centerText = isChecked }
        binding.cbLoop.setOnCheckedChangeListener { _, isChecked -> prefs.loopText = isChecked }
        binding.cbTapToPlay.setOnCheckedChangeListener { _, isChecked -> prefs.tapToPlay = isChecked }
        binding.cbHideTime.setOnCheckedChangeListener { _, isChecked -> prefs.hideTime = isChecked }
        binding.cbHideControls.setOnCheckedChangeListener { _, isChecked -> prefs.hideControlsWhileScrolling = isChecked }

        binding.btnResetSize.setOnClickListener {
            prefs.resetFloatingSize()
            Toast.makeText(this, "Floating window size reset", Toast.LENGTH_SHORT).show()
        }

        binding.btnSavePreset.setOnClickListener {
            prefs.savePreset()
            Toast.makeText(this, "Preset saved", Toast.LENGTH_SHORT).show()
        }

        binding.btnLoadPreset.setOnClickListener {
            if (prefs.loadPreset()) {
                bindValues()
                Toast.makeText(this, "Preset loaded", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "No saved preset found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun bindValues() {
        binding.seekSpeed.progress = prefs.speed
        binding.tvSpeedLabel.text = "Speed: ${prefs.speed}"

        binding.seekFontSize.progress = prefs.fontSize
        binding.tvFontSizeLabel.text = "Font size: ${prefs.fontSize}"

        binding.seekDelay.progress = prefs.delaySeconds
        binding.tvDelayLabel.text = "Delay: ${prefs.delaySeconds} Secs"

        binding.seekOpacity.progress = prefs.floatingOpacityPercent
        binding.tvOpacityLabel.text = "Opacity: ${prefs.floatingOpacityPercent}%"

        binding.cbMirrored.isChecked = prefs.mirrored
        binding.cbMirrorVertically.isChecked = prefs.mirrorVertically
        binding.cbCenter.isChecked = prefs.centerText
        binding.cbLoop.isChecked = prefs.loopText
        binding.cbTapToPlay.isChecked = prefs.tapToPlay
        binding.cbHideTime.isChecked = prefs.hideTime
        binding.cbHideControls.isChecked = prefs.hideControlsWhileScrolling
    }

    private fun simpleSeek(onChanged: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onChanged(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }
}
