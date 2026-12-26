```kotlin
package com.ultron.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatusBadge: TextView
    private lateinit var tvCoreLabel: TextView
    private lateinit var tvTranscript: TextView
    private lateinit var tvVoiceInfo: TextView
    private lateinit var tvBrainMode: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnUltronCore: FrameLayout
    private lateinit var btnLanguage: Button
    private lateinit var btnToggleOverlay: Button
    private lateinit var btnSwitchVoice: Button
    private lateinit var btnPermAccessibility: Button
    private lateinit var btnPermOverlay: Button
    private lateinit var btnPermRuntime: Button
    private lateinit var btnPermWriteSettings: Button
    private lateinit var etApiKey: EditText
    private lateinit var btnSaveApiKey: Button
    private lateinit var etManualCmd: EditText
    private lateinit var btnRunManual: Button

    private lateinit var voiceManager: UltronVoiceManager
    private lateinit var commandEngine: UltronCommandEngine
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var isListening = false
    private var isExecuting = false

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        commandEngine.device.refreshContactCacheAsync()
        refreshPermissionBadges()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        commandEngine = UltronCommandEngine(this)

        val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
        val savedKey = prefs.getString("gemini_api_key", "").orEmpty()
        etApiKey.setText(savedKey)
        updateBrainModeLabel(savedKey)

        val savedLang = prefs.getString("lang_tag", "hi-IN") ?: "hi-IN"
        btnLanguage.text = if (savedLang == "hi-IN") "HINGLISH" else "ENGLISH"

        voiceManager = UltronVoiceManager(
            context = this,
            onListeningChanged = { active ->
                isListening = active
                if (!isExecuting) {
                    tvStatusBadge.text = if (active) "LISTENING • SPEAK NOW" else "ULTRON v4 • LIVE WORLD GK READY"
                    tvCoreLabel.text = if (active) "LISTENING..." else "TAP OR SAY\nHEY ULTRON"
                }
            },
            onPartialText = { partial -> tvTranscript.text = partial },
            onFinalCommand = { command ->
                tvTranscript.text = "\"$command\""
                executeAndSpeak(command)
            },
            onErrorMsg = { err ->
                if (err != "NO_MATCH" && err != "TIMEOUT") {
                    appendLog("ERR: $err")
                    tvTranscript.text = err
                }
            },
            onVoiceReady = { label ->
                runOnUiThread { tvVoiceInfo.text = "Active Male Voice: $label" }
            }
        )
        voiceManager.languageTag = savedLang

        btnUltronCore.setOnClickListener {
            if (!hasMicPermission()) {
                requestAllRuntimePermissions()
                return@setOnClickListener
            }
            if (isListening) {
                voiceManager.stopListening()
            } else {
                voiceManager.stopSpeaking()
                voiceManager.playWakeChimeAndVibrate()
                voiceManager.startListening()
            }
        }

        btnSwitchVoice.setOnClickListener {
            val label = voiceManager.cycleMaleVoice()
            tvVoiceInfo.text = "Active Male Voice: $label"
            appendLog("Male voice switched: $label")
        }

        btnLanguage.setOnClickListener {
            val next = if (voiceManager.languageTag == "hi-IN") "en-IN" else "hi-IN"
            voiceManager.languageTag = next
            prefs.edit().putString("lang_tag", next).apply()
            btnLanguage.text = if (next == "hi-IN") "HINGLISH" else "ENGLISH"
            appendLog("Language set: $next")
        }

        btnToggleOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                openOverlayPermission()
                return@setOnClickListener
            }
            if (!hasMicPermission()) {
                requestAllRuntimePermissions()
                return@setOnClickListener
            }
            val serviceIntent = Intent(this, UltronOverlayService::class.java)
            if (UltronOverlayService.isRunning) {
                stopService(serviceIntent)
                btnToggleOverlay.text = "START HEY ULTRON"
                appendLog("Hey Ultron background mode stopped.")
            } else {
                ContextCompat.startForegroundService(this, serviceIntent)
                btnToggleOverlay.text = "STOP HEY ULTRON"
                appendLog("Hey Ultron wake-word + Floating Orb active!")
            }
        }

        btnPermAccessibility.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btnPermOverlay.setOnClickListener { openOverlayPermission() }
        btnPermRuntime.setOnClickListener { requestAllRuntimePermissions() }
        btnPermWriteSettings.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:$packageName") })
        }

        btnSaveApiKey.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            prefs.edit().putString("gemini_api_key", key).apply()
            GeminiBrain.clearHistory()
            updateBrainModeLabel(key)
            Toast.makeText(this, "API key updated", Toast.LENGTH_SHORT).show()
            appendLog(if (key.isNotEmpty()) "Live Google Search AI (Gemini Helium) enabled!" else "Switched to Free Live Web GK mode.")
        }

        btnRunManual.setOnClickListener {
            val cmd = etManualCmd.text.toString().trim()
            if (cmd.isNotEmpty()) {
                etManualCmd.text.clear()
                executeAndSpeak(cmd)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionBadges()
        btnToggleOverlay.text = if (UltronOverlayService.isRunning) "STOP HEY ULTRON" else "START HEY ULTRON"
    }

    private fun updateBrainModeLabel(key: String) {
        tvBrainMode.text = if (key.isNotBlank()) {
            "Live Mode: FULL Google Search Grounded AI (Gemini Helium / 3.5) + Free Fallback"
        } else {
            "Live Mode: Free Live Web GK (Wikipedia + DuckDuckGo + Google News + Weather). Full Google Search AI ke liye Gemini key dalein."
        }
    }

    private fun executeAndSpeak(command: String) {
        if (isExecuting) return
        isExecuting = true
        appendLog("YOU: $command")
        tvStatusBadge.text = "SEARCHING / EXECUTING..."
        val apiKey = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
            .getString("gemini_api_key", "").orEmpty()

        uiScope.launch {
            try {
                val reply = commandEngine.execute(command, apiKey)
                appendLog("ULTRON: $reply")
                tvTranscript.text = reply
                voiceManager.speak(reply)
            } finally {
                isExecuting = false
                tvStatusBadge.text = "ULTRON v4 • LIVE WORLD GK READY"
                tvCoreLabel.text = "TAP OR SAY\nHEY ULTRON"
            }
        }
    }

    private fun refreshPermissionBadges() {
        val accOk = UltronAccessibilityService.isRunning()
        val overlayOk = Settings.canDrawOverlays(this)
        val runtimeOk = hasMicPermission() &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val writeOk = Settings.System.canWrite(this)

        btnPermAccessibility.text = if (accOk) "✓ 1. Accessibility Control (ACTIVE)" else "○ 1. Enable Accessibility Control (Required)"
        btnPermOverlay.text = if (overlayOk) "✓ 2. Display Over Other Apps (GRANTED)" else "○ 2. Allow Display Over Other Apps"
        btnPermRuntime.text = if (runtimeOk) "✓ 3. Mic, Phone & Contacts (GRANTED)" else "○ 3. Grant Mic, Phone & Contacts"
        btnPermWriteSettings.text = if (writeOk) "✓ 4. Modify System Settings (GRANTED)" else "○ 4. Allow Modify System Settings"
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestAllRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        runtimePermissionLauncher.launch(perms.toTypedArray())
    }

    private fun openOverlayPermission() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun appendLog(line: String) {
        val current = tvLog.text.toString()
        tvLog.text = "$line\n$current".lines().take(24).joinToString("\n")
    }

    private fun bindViews() {
        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvCoreLabel = findViewById(R.id.tvCoreLabel)
        tvTranscript = findViewById(R.id.tvTranscript)
        tvVoiceInfo = findViewById(R.id.tvVoiceInfo)
        tvBrainMode = findViewById(R.id.tvBrainMode)
        tvLog = findViewById(R.id.tvLog)
        btnUltronCore = findViewById(R.id.btnUltronCore)
        btnLanguage = findViewById(R.id.btnLanguage)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        btnSwitchVoice = findViewById(R.id.btnSwitchVoice)
        btnPermAccessibility = findViewById(R.id.btnPermAccessibility)
        btnPermOverlay = findViewById(R.id.btnPermOverlay)
        btnPermRuntime = findViewById(R.id.btnPermRuntime)
        btnPermWriteSettings = findViewById(R.id.btnPermWriteSettings)
        etApiKey = findViewById(R.id.etApiKey)
        btnSaveApiKey = findViewById(R.id.btnSaveApiKey)
        etManualCmd = findViewById(R.id.etManualCmd)
        btnRunManual = findViewById(R.id.btnRunManual)
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.destroy()
        uiScope.cancel()
    }
}
```
