package com.subelixcore.promptora.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.subelixcore.promptora.R
import com.subelixcore.promptora.data.AppDatabase
import com.subelixcore.promptora.data.PromptoraPrefs
import com.subelixcore.promptora.data.ScriptEntity
import com.subelixcore.promptora.databinding.ActivityMainBinding
import com.subelixcore.promptora.service.FloatingOverlayService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PromptoraPrefs
    private lateinit var adapter: ScriptAdapter
    private var searchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PromptoraPrefs(this)
        val dao = AppDatabase.getInstance(this).scriptDao()

        adapter = ScriptAdapter(
            onCardClick = { script ->
                startActivity(
                    Intent(this, EditorActivity::class.java).putExtra("SCRIPT_ID", script.id)
                )
            },
            onPlayClick = { script -> launchScript(script) },
            onCardLongClick = { script ->
                AlertDialog.Builder(this)
                    .setTitle("Delete script?")
                    .setMessage("This action cannot be undone.")
                    .setPositiveButton("Delete") { _, _ ->
                        lifecycleScope.launch { dao.delete(script) }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )

        binding.rvScripts.layoutManager = GridLayoutManager(this, 2)
        binding.rvScripts.adapter = adapter

        updateModeToggleUi()

        binding.tabFloating.setOnClickListener {
            prefs.playMode = "floating"
            updateModeToggleUi()
        }

        binding.tabFullScreen.setOnClickListener {
            prefs.playMode = "fullscreen"
            updateModeToggleUi()
        }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnMenu.setOnClickListener {
            Toast.makeText(
                this,
                "Promptora v1.0.0 — Subelix Core Technologies",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.fabNewScript.setOnClickListener {
            startActivity(Intent(this, EditorActivity::class.java))
        }

        binding.btnClearSearch.setOnClickListener {
            binding.etSearch.setText("")
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim().orEmpty()
                binding.btnClearSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                observeScripts(query)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        observeScripts("")
    }

    private fun observeScripts(rawQuery: String) {
        val dao = AppDatabase.getInstance(this).scriptDao()
        searchJob?.cancel()
        searchJob = lifecycleScope.launch {
            val flow = if (rawQuery.isBlank()) {
                dao.getAllScripts()
            } else {
                val ftsQuery = rawQuery
                    .replace(Regex("[\"*^]"), " ")
                    .trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                    .joinToString(" ") { "$it*" }
                dao.searchScripts(ftsQuery)
            }
            flow.collectLatest { list ->
                adapter.submitList(list)
                binding.tvEmptyState.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun updateModeToggleUi() {
        val isFloating = prefs.playMode == "floating"
        val cyan = getColor(R.color.accent_cyan)
        val onAccent = getColor(R.color.text_on_accent)
        val secondary = getColor(R.color.text_secondary)

        if (isFloating) {
            binding.tabFloating.setBackgroundColor(cyan)
            binding.tabFloating.setTextColor(onAccent)
            binding.tabFullScreen.setBackgroundColor(Color.TRANSPARENT)
            binding.tabFullScreen.setTextColor(secondary)
        } else {
            binding.tabFullScreen.setBackgroundColor(cyan)
            binding.tabFullScreen.setTextColor(onAccent)
            binding.tabFloating.setBackgroundColor(Color.TRANSPARENT)
            binding.tabFloating.setTextColor(secondary)
        }
    }

    private fun launchScript(script: ScriptEntity) {
        if (prefs.playMode == "fullscreen") {
            startActivity(
                Intent(this, FullScreenPlayerActivity::class.java)
                    .putExtra("SCRIPT_TEXT", script.content)
                    .putExtra("SCRIPT_TITLE", script.title)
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
            putExtra("SCRIPT_TEXT", script.content)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
