package com.subelixcore.promptora.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.subelixcore.promptora.data.AppDatabase
import com.subelixcore.promptora.data.PromptoraPrefs
import com.subelixcore.promptora.data.ScriptEntity
import com.subelixcore.promptora.databinding.ActivityEditorBinding
import com.subelixcore.promptora.service.FloatingOverlayService
import kotlinx.coroutines.launch

class EditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditorBinding
    private lateinit var prefs: PromptoraPrefs
    private var currentScriptId: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PromptoraPrefs(this)
        currentScriptId = intent.getLongExtra("SCRIPT_ID", 0L)

        if (currentScriptId != 0L) {
            lifecycleScope.launch {
                val script = AppDatabase.getInstance(this@EditorActivity)
                    .scriptDao()
                    .getScriptById(currentScriptId)
                script?.let {
                    binding.etTitle.setText(it.title)
                    binding.etContent.setText(it.content)
                }
            }
        }

        binding.btnBack.setOnClickListener {
            saveAndClose()
        }

        binding.btnSave.setOnClickListener {
            lifecycleScope.launch {
                saveScript()
                Toast.makeText(this@EditorActivity, "Saved", Toast.LENGTH_SHORT).show()
            }
        }

        binding.fabPlay.setOnClickListener {
            val text = binding.etContent.text.toString()
            if (text.isBlank()) {
                Toast.makeText(this, "Type or paste your script first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            lifecycleScope.launch {
                saveScript()
                launchPlayer(text, binding.etTitle.text.toString())
            }
        }
    }

    private suspend fun saveScript() {
        val title = binding.etTitle.text.toString().trim()
        val content = binding.etContent.text.toString()
        if (title.isBlank() && content.isBlank()) return

        val dao = AppDatabase.getInstance(this).scriptDao()
        val now = System.currentTimeMillis()
        if (currentScriptId == 0L) {
            currentScriptId = dao.insert(
                ScriptEntity(title = title, content = content, createdAt = now, updatedAt = now)
            )
        } else {
            val existing = dao.getScriptById(currentScriptId)
            dao.update(
                ScriptEntity(
                    id = currentScriptId,
                    title = title,
                    content = content,
                    tagCount = existing?.tagCount ?: 0,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
            )
        }
    }

    private fun saveAndClose() {
        lifecycleScope.launch {
            saveScript()
            finish()
        }
    }

    private fun launchPlayer(text: String, title: String) {
        if (prefs.playMode == "fullscreen") {
            startActivity(
                Intent(this, FullScreenPlayerActivity::class.java)
                    .putExtra("SCRIPT_TEXT", text)
                    .putExtra("SCRIPT_TITLE", title)
            )
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Allow 'Display over other apps' for the floating teleprompter",
                Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }

        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            putExtra("SCRIPT_TEXT", text)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
