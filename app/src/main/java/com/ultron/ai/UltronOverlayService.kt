```kotlin
package com.ultron.ai

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class UltronOverlayService : Service() {
  companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
        private const val CHANNEL_ID = "ultron_overlay_channel"
        private const val NOTIF_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private var orbView: View? = null
    private lateinit var voiceManager: UltronVoiceManager
    private lateinit var commandEngine: UltronCommandEngine
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var awaitingActiveCommand = false
    private var consecutiveFailures = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForegroundCompat()

        commandEngine = UltronCommandEngine(this)
        val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)

        voiceManager = UltronVoiceManager(
            context = this,
            onListeningChanged = { listening ->
                val icon = orbView?.findViewById<TextView>(R.id.tvOrbIcon)
                icon?.text = when {
                    awaitingActiveCommand -> "◉"
                    listening -> "U"
                    else -> "·"
                }
            },
            onPartialText = {},
            onFinalCommand = { spoken ->
                consecutiveFailures = 0
                awaitingActiveCommand = false
                voiceManager.wakeWordOnlyMode = true
                serviceScope.launch {
                    val key = prefs.getString("gemini_api_key", "").orEmpty()
                    val reply = commandEngine.execute(spoken, key)
                    voiceManager.speak(reply) {
                        scheduleWakeRestart(350L)
                    }
                }
            },
            onErrorMsg = { err ->
                awaitingActiveCommand = false
                voiceManager.wakeWordOnlyMode = true

                when (err) {
                    "PERMISSION_DENIED", "AUDIO_ERROR" -> {
                        orbView?.findViewById<TextView>(R.id.tvOrbIcon)?.text = "!"
                    }
                    "NO_MATCH", "TIMEOUT" -> {
                        consecutiveFailures = 0
                        scheduleWakeRestart(550L)
                    }
                    "BUSY" -> {
                        consecutiveFailures++
                        scheduleWakeRestart((900L * consecutiveFailures).coerceAtMost(4000L))
                    }
                    else -> {
                      consecutiveFailures++
                        if (consecutiveFailures <= 5) {
                            scheduleWakeRestart((1000L * consecutiveFailures).coerceAtMost(5000L))
                        } else {
                            orbView?.findViewById<TextView>(R.id.tvOrbIcon)?.text = "·"
                        }
                    }
                }
            },
            onWakeWordTriggered = {
                consecutiveFailures = 0
                awaitingActiveCommand = true
                voiceManager.wakeWordOnlyMode = false
                orbView?.findViewById<TextView>(R.id.tvOrbIcon)?.text = "◉"
                voiceManager.speak("Haan, bolo.") {
                    if (isRunning) voiceManager.startListening()
                }
            }
        )
        voiceManager.languageTag = prefs.getString("lang_tag", "hi-IN") ?: "hi-IN"
        voiceManager.wakeWordOnlyMode = true

        setupFloatingOrb()
        scheduleWakeRestart(400L)
    }
    private fun scheduleWakeRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (isRunning) voiceManager.startListening()
        }, delayMs)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingOrb() {
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            orbView = LayoutInflater.from(this).inflate(R.layout.overlay_ultron_orb, null)

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 24
                y = 260
            }

            var initialX = 0
            var initialY = 0
            var touchX = 0f
            var touchY = 0f

            orbView?.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initialX - (event.rawX - touchX).toInt()
                        params.y = initialY + (event.rawY - touchY).toInt()
                        windowManager.updateViewLayout(orbView, params)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = abs(event.rawX - touchX)
                        val dy = abs(event.rawY - touchY)
                        if (dx < 15 && dy < 15) {
                            mainHandler.removeCallbacksAndMessages(null)
                            consecutiveFailures = 0
                            awaitingActiveCommand = true
                            voiceManager.wakeWordOnlyMode = false
                            voiceManager.playWakeChimeAndVibrate()
                            voiceManager.startListening()
                        }
                        true
                    }
                    else -> false
                }
            }

            windowManager.addView(orbView, params)
        } catch (_: Exception) {
            orbView = null
        }
    }
private fun startForegroundCompat() {
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Ultron AI Listening")
            .setContentText("Say 'Hey Ultron' or tap floating orb.")
            .setSmallIcon(R.drawable.ic_ultron_launcher)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ultron AI Hey Ultron Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }
    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            if (orbView != null && orbView?.isAttachedToWindow == true) {
                windowManager.removeViewImmediate(orbView)
            }
        } catch (_: Exception) {}
        orbView = null
        voiceManager.destroy()
        serviceScope.cancel()
    }
}
```
