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
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PromptoraPrefs
    private lateinit var adapter: ScriptAdapter
    private var searchJob: Job? = null
    private var currentSortMode = 0 // 0=Newest, 1=Oldest, 2=Most Words, 3=Title A-Z

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) exportScriptsToJson(uri)
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importScriptsFromJson(uri)
        }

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
                val pinLabel = if (script.isPinned) "Unpin script" else "Pin to top"
                val options = arrayOf(pinLabel, "Share text", "Delete script")
                AlertDialog.Builder(this)
                    .setTitle(script.title.ifBlank { "Script options" })
                    .setItems(options) { _, which ->
                        when (which) {
                            0 -> lifecycleScope.launch(Dispatchers.IO) {
                                dao.update(script.copy(isPinned = !script.isPinned))
                            }
                            1 -> {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, script.title)
                                    putExtra(Intent.EXTRA_TEXT, script.content)
                                }
                                startActivity(Intent.createChooser(sendIntent, "Share script"))
                            }
                            2 -> AlertDialog.Builder(this)
                                .setTitle("Delete script?")
                                .setMessage("This action cannot be undone.")
                                .setPositiveButton("Delete") { _, _ ->
                                    lifecycleScope.launch(Dispatchers.IO) { dao.delete(script) }
                                }
                                .setNegativeButton("Cancel", null)
                                .show()
                        }
                    }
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

        binding.btnMenu.setOnClickListener { showMainMenu() }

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

    private fun showMainMenu() {
        val items = arrayOf(
            "Sort scripts",
            "Export backup (JSON)",
            "Restore backup (JSON)",
            "About Promptora"
        )
        AlertDialog.Builder(this)
            .setTitle("Promptora Menu")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showSortDialog()
                    1 -> {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportBackupLauncher.launch("promptora_backup_$stamp.json")
                    }
                    2 -> importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                    3 -> showAboutDialog()
                }
            }
            .show()
    }

    private fun showSortDialog() {
        val modes = arrayOf("Newest first", "Oldest first", "Most words", "Title A–Z")
        AlertDialog.Builder(this)
            .setTitle("Sort scripts")
            .setSingleChoiceItems(modes, currentSortMode) { dialog, which ->
                currentSortMode = which
                observeScripts(binding.etSearch.text?.toString()?.trim().orEmpty())
                dialog.dismiss()
            }
            .show()
    }

    private fun showAboutDialog() {
        AlertDialog.Builder(this)
            .setTitle("Promptora v1.1.0")
            .setMessage(
                "Developed by Subelix Core Technologies\n\n" +
                    "A fast, offline-first teleprompter built for creators, presenters, and speakers.\n\n" +
                    "Features:\n" +
                    "• Floating overlay & collapsible bubble\n" +
                    "• Full-screen reading mode with focus guide\n" +
                    "• Instant SQLite FTS4 search\n" +
                    "• Auto-save on exit & offline JSON backups\n" +
                    "• Share text directly into Promptora"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun exportScriptsToJson(uri: Uri) {
        lifecycleScope.launch {
            try {
                val scripts = withContext(Dispatchers.IO) {
                    AppDatabase.getInstance(this@MainActivity).scriptDao().getAllScriptsOnce()
                }
                val arr = JSONArray()
                for (s in scripts) {
                    arr.put(
                        JSONObject().apply {
                            put("title", s.title)
                            put("content", s.content)
                            put("tagCount", s.tagCount)
                            put("isPinned", s.isPinned)
                            put("createdAt", s.createdAt)
                            put("updatedAt", s.updatedAt)
                        }
                    )
                }
                val root = JSONObject().apply {
                    put("app", "Promptora")
                    put("version", 1)
                    put("exportedAt", System.currentTimeMillis())
                    put("scripts", arr)
                }
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(root.toString(2).toByteArray(Charsets.UTF_8))
                    }
                }
                Toast.makeText(
                    this@MainActivity,
                    "Exported ${scripts.size} scripts",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Backup failed: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun importScriptsFromJson(uri: Uri) {
        lifecycleScope.launch {
            try {
                val jsonText = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } ?: return@launch

                val root = JSONObject(jsonText)
                val arr = root.getJSONArray("scripts")
                val imported = mutableListOf<ScriptEntity>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    imported.add(
                        ScriptEntity(
                            title = obj.optString("title", ""),
                            content = obj.optString("content", ""),
                            tagCount = obj.optInt("tagCount", 0),
                            isPinned = obj.optBoolean("isPinned", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
                withContext(Dispatchers.IO) {
                    AppDatabase.getInstance(this@MainActivity).scriptDao().insertAll(imported)
                }
                Toast.makeText(
                    this@MainActivity,
                    "Restored ${imported.size} scripts",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Restore failed: invalid backup file",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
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
                val sorted = when (currentSortMode) {
                    1 -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenBy { it.updatedAt })
                    2 -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenByDescending { it.wordCount })
                    3 -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenBy { it.title.lowercase() })
                    else -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenByDescending { it.updatedAt })
                }
                adapter.submitList(sorted)
                binding.tvEmptyState.visibility = if (sorted.isEmpty()) View.VISIBLE else View.GONE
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
