package com.subelixcore.promptora.ui

import android.content.Context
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
import androidx.activity.OnBackPressedCallback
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
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PromptoraPrefs
    private lateinit var adapter: ScriptAdapter
    private var searchJob: Job? = null
    private var currentSortMode = 0 // 0=Newest, 1=Oldest, 2=Most Words, 3=Title A-Z

    private var isRecycleBinMode = false
    private val selectedIds = mutableSetOf<Long>()
    private var currentDisplayedList: List<ScriptEntity> = emptyList()

    private val binPrefs by lazy { getSharedPreferences("promptora_bin_prefs", Context.MODE_PRIVATE) }
    private var retentionDays: Int
        get() = binPrefs.getInt("retention_days", 30)
        set(value) = binPrefs.edit().putInt("retention_days", value).apply()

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

        // Silently purge expired items from the Recycle Bin
        lifecycleScope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.toLong())
            dao.purgeExpiredDeleted(cutoff)
        }

        adapter = ScriptAdapter(
            onCardClick = { script ->
                if (selectedIds.isNotEmpty()) {
                    toggleSelection(script.id)
                } else if (isRecycleBinMode) {
                    showSingleBinItemDialog(script)
                } else {
                    startActivity(
                        Intent(this, EditorActivity::class.java).putExtra("SCRIPT_ID", script.id)
                    )
                }
            },
            onPlayClick = { script -> launchScript(script) },
            onCardLongClick = { script ->
                if (selectedIds.isEmpty()) {
                    selectedIds.add(script.id)
                    refreshSelectionUi()
                    showSelectionActionsDialog()
                } else {
                    toggleSelection(script.id)
                }
            }
        )

        binding.rvScripts.layoutManager = GridLayoutManager(this, 2)
        binding.rvScripts.adapter = adapter

        // Back button exits selection mode or Recycle Bin before closing app
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    selectedIds.isNotEmpty() -> clearSelection()
                    isRecycleBinMode -> exitRecycleBin()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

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
            if (selectedIds.isNotEmpty()) {
                showSelectionActionsDialog()
            } else {
                showMainMenu()
            }
        }

        binding.fabNewScript.setOnClickListener {
            if (selectedIds.isNotEmpty()) {
                showSelectionActionsDialog()
            } else if (isRecycleBinMode) {
                showRecycleBinMenu()
            } else {
                startActivity(Intent(this, EditorActivity::class.java))
            }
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

    private fun toggleSelection(id: Long) {
        if (selectedIds.contains(id)) selectedIds.remove(id) else selectedIds.add(id)
        refreshSelectionUi()
    }

    private fun clearSelection() {
        selectedIds.clear()
        refreshSelectionUi()
    }

    private fun refreshSelectionUi() {
        adapter.selectedIds = selectedIds.toSet()
        adapter.isRecycleBinMode = isRecycleBinMode
        adapter.retentionDays = retentionDays
        adapter.notifyDataSetChanged()
        if (selectedIds.isNotEmpty()) {
            binding.etSearch.hint = "${selectedIds.size} selected — tap Menu for actions"
        } else {
            binding.etSearch.hint = if (isRecycleBinMode) {
                "Recycle Bin ($retentionDays days)"
            } else {
                "Search titles or script text..."
            }
        }
    }

    private fun showSelectionActionsDialog() {
        val dao = AppDatabase.getInstance(this).scriptDao()
        val ids = selectedIds.toList()
        if (ids.isEmpty()) return

        if (isRecycleBinMode) {
            val actions = arrayOf(
                "Restore ${ids.size} selected",
                "Delete ${ids.size} forever",
                "Select all (${currentDisplayedList.size})",
                "Cancel selection"
            )
            AlertDialog.Builder(this)
                .setTitle("${ids.size} selected in Recycle Bin")
                .setItems(actions) { _, which ->
                    when (which) {
                        0 -> lifecycleScope.launch(Dispatchers.IO) {
                            dao.restoreFromRecycleBin(ids)
                            withContext(Dispatchers.Main) {
                                clearSelection()
                                Toast.makeText(this@MainActivity, "Restored ${ids.size} scripts", Toast.LENGTH_SHORT).show()
                            }
                        }
                        1 -> confirmPermanentDelete(ids)
                        2 -> {
                            selectedIds.addAll(currentDisplayedList.map { it.id })
                            refreshSelectionUi()
                            showSelectionActionsDialog()
                        }
                        3 -> clearSelection()
                    }
                }
                .show()
        } else {
            val actions = arrayOf(
                "Move ${ids.size} to Recycle Bin",
                "Pin / Unpin selected",
                "Select all (${currentDisplayedList.size})",
                "Cancel selection"
            )
            AlertDialog.Builder(this)
                .setTitle("${ids.size} scripts selected")
                .setItems(actions) { _, which ->
                    when (which) {
                        0 -> lifecycleScope.launch(Dispatchers.IO) {
                            dao.moveToRecycleBin(ids, System.currentTimeMillis())
                            withContext(Dispatchers.Main) {
                                clearSelection()
                                Toast.makeText(this@MainActivity, "Moved ${ids.size} to Recycle Bin", Toast.LENGTH_SHORT).show()
                            }
                        }
                        1 -> lifecycleScope.launch(Dispatchers.IO) {
                            currentDisplayedList.filter { ids.contains(it.id) }.forEach { s ->
                                dao.update(s.copy(isPinned = !s.isPinned))
                            }
                            withContext(Dispatchers.Main) { clearSelection() }
                        }
                        2 -> {
                            selectedIds.addAll(currentDisplayedList.map { it.id })
                            refreshSelectionUi()
                            showSelectionActionsDialog()
                        }
                        3 -> clearSelection()
                    }
                }
                .show()
        }
    }

    private fun showSingleBinItemDialog(script: ScriptEntity) {
        val dao = AppDatabase.getInstance(this).scriptDao()
        val options = arrayOf("Restore script", "Delete forever", "Select multiple")
        AlertDialog.Builder(this)
            .setTitle(script.title.ifBlank { "Deleted script" })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> lifecycleScope.launch(Dispatchers.IO) {
                        dao.restoreFromRecycleBin(listOf(script.id))
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Script restored", Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> confirmPermanentDelete(listOf(script.id))
                    2 -> {
                        selectedIds.add(script.id)
                        refreshSelectionUi()
                    }
                }
            }
            .show()
    }

    private fun confirmPermanentDelete(ids: List<Long>) {
        val dao = AppDatabase.getInstance(this).scriptDao()
        AlertDialog.Builder(this)
            .setTitle("Delete ${ids.size} forever?")
            .setMessage("These scripts will be permanently removed and cannot be restored.")
            .setPositiveButton("Delete Forever") { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    dao.deletePermanentlyByIds(ids)
                    withContext(Dispatchers.Main) { clearSelection() }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun enterRecycleBin() {
        isRecycleBinMode = true
        selectedIds.clear()
        refreshSelectionUi()
        observeScripts("")
        Toast.makeText(this, "Showing Recycle Bin", Toast.LENGTH_SHORT).show()
    }

    private fun exitRecycleBin() {
        isRecycleBinMode = false
        selectedIds.clear()
        refreshSelectionUi()
        observeScripts(binding.etSearch.text?.toString()?.trim().orEmpty())
    }

    private fun showRecycleBinMenu() {
        val dao = AppDatabase.getInstance(this).scriptDao()
        val items = arrayOf(
            "Back to Scripts",
            "Retention: $retentionDays days",
            "Empty Recycle Bin"
        )
        AlertDialog.Builder(this)
            .setTitle("Recycle Bin")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> exitRecycleBin()
                    1 -> showRetentionDialog()
                    2 -> AlertDialog.Builder(this)
                        .setTitle("Empty Recycle Bin?")
                        .setMessage("All deleted scripts will be permanently removed.")
                        .setPositiveButton("Empty") { _, _ ->
                            lifecycleScope.launch(Dispatchers.IO) {
                                dao.emptyRecycleBin()
                                withContext(Dispatchers.Main) { clearSelection() }
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            .show()
    }

    private fun showMainMenu() {
        if (isRecycleBinMode) {
            showRecycleBinMenu()
            return
        }
        val items = arrayOf(
            "Recycle Bin",
            "Retention period ($retentionDays days)",
            "Sort scripts",
            "Export backup (JSON)",
            "Restore backup (JSON)",
            "About Promptora"
        )
        AlertDialog.Builder(this)
            .setTitle("Promptora Menu")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> enterRecycleBin()
                    1 -> showRetentionDialog()
                    2 -> showSortDialog()
                    3 -> {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportBackupLauncher.launch("promptora_backup_$stamp.json")
                    }
                    4 -> importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                    5 -> showAboutDialog()
                }
            }
            .show()
    }

    private fun showRetentionDialog() {
        val labels = arrayOf("30 days (default)", "3 months (90 days)", "6 months (180 days)", "1 year (365 days)")
        val values = intArrayOf(30, 90, 180, 365)
        val checked = values.indexOf(retentionDays).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Recycle Bin retention")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                retentionDays = values[which]
                refreshSelectionUi()
                Toast.makeText(this, "Retention set to ${values[which]} days", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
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
            .setTitle("Promptora v1.2.0")
            .setMessage(
                "Developed by Subelix Core Technologies\n\n" +
                    "A fast, offline-first teleprompter built for creators, presenters, and speakers.\n\n" +
                    "Features:\n" +
                    "• Floating overlay & collapsible bubble\n" +
                    "• Full-screen reading mode with focus guide\n" +
                    "• Instant SQLite FTS4 search\n" +
                    "• Multi-select & Recycle Bin with custom retention\n" +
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
            val flow = if (isRecycleBinMode) {
                dao.getDeletedScripts()
            } else if (rawQuery.isBlank()) {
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
                val sorted = if (isRecycleBinMode) {
                    list
                } else {
                    when (currentSortMode) {
                        1 -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenBy { it.updatedAt })
                        2 -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenByDescending { it.wordCount })
                        3 -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenBy { it.title.lowercase() })
                        else -> list.sortedWith(compareByDescending<ScriptEntity> { it.isPinned }.thenByDescending { it.updatedAt })
                    }
                }
                currentDisplayedList = sorted
                adapter.isRecycleBinMode = isRecycleBinMode
                adapter.retentionDays = retentionDays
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
