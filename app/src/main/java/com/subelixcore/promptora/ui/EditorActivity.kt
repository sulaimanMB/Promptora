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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditorBinding
    private lateinit var prefs: PromptoraPrefs
    private var currentScriptId: Long = 0L
    private var lastSavedTitle: String = ""
    private var lastSavedContent: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PromptoraPrefs(this)
        currentScriptId = intent.getLongExtra("SCRIPT_ID", 0L)

        // Handle text shared into Promptora from other apps (WhatsApp, Chrome, Notes)
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val sharedTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
            binding.etTitle.setText(sharedTitle)
            binding.etContent.setText(sharedText)
        } else if (currentScriptId != 0L) {
            lifecycleScope.launch {
                val script = AppDatabase.getInstance(this@EditorActivity)
                    .scriptDao()
                    .getScriptById(currentScriptId)
                script?.let {
                    lastSavedTitle = it.title
                    lastSavedContent = it.content
                    binding.etTitle.setText(it.title)
                    binding.etContent.setText(it.content)
                }
            }
        }

        binding.btnBack.setOnClickListener { finish() }

        binding.btnSave.setOnClickListener {
            lifecycleScope.launch {
                saveScriptAsync()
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
                saveScriptAsync()
                launchPlayer(text, binding.etTitle.text.toString())
            }
        }
    }

    override fun onPause() {
        super.onPause()
        val title = binding.etTitle.text.toString().trim()
        val content = binding.etContent.text.toString()

        if (title.isBlank() && content.isBlank()) return
        if (title == lastSavedTitle && content == lastSavedContent) return

        val scriptIdSnapshot = currentScriptId
        val appContext = applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            persistScript(appContext, scriptIdSnapshot, title, content)
        }

        lastSavedTitle = title
        lastSavedContent = content
    }

    private suspend fun saveScriptAsync() {
        val title = binding.etTitle.text.toString().trim()
        val content = binding.etContent.text.toString()
        if (title.isBlank() && content.isBlank()) return

        val newId = withContext(Dispatchers.IO) {
            persistScript(applicationContext, currentScriptId, title, content)
        }
        currentScriptId = newId
        lastSavedTitle = title
        lastSavedContent = content
    }

    private suspend fun persistScript(
        context: android.content.Context,
        scriptId: Long,
        title: String,
        content: String
    ): Long {
        val dao = AppDatabase.getInstance(context).scriptDao()
        val now = System.currentTimeMillis()
        return if (scriptId == 0L) {
            dao.insert(
                ScriptEntity(
                    title = title,
                    content = content,
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            val existing = dao.getScriptById(scriptId)
            dao.update(
                ScriptEntity(
                    id = scriptId,
                    title = title,
                    content = content,
                    tagCount = existing?.tagCount ?: 0,
                    isPinned = existing?.isPinned ?: false,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
            )
            scriptId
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
