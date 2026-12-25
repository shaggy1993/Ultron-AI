```kotlin
package com.ultron.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class UltronAccessibilityService : AccessibilityService() {

    companion object {
             @Volatile
        var instance: UltronAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        instance = null
    }
       fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun lockScreen(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) else false
     fun takeScreenshot(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) else false

    fun scrollDown(): Boolean = performSwipe(0.5f, 0.78f, 0.5f, 0.22f, 240L)
    fun scrollUp(): Boolean = performSwipe(0.5f, 0.24f, 0.5f, 0.78f, 240L)
    fun swipeLeft(): Boolean = performSwipe(0.84f, 0.5f, 0.16f, 0.5f, 220L)
    fun swipeRight(): Boolean = performSwipe(0.16f, 0.5f, 0.84f, 0.5f, 220L)

    private fun performSwipe(
        startXRatio: Float,
        startYRatio: Float,
        endXRatio: Float,
        endYRatio: Float,
        durationMs: Long
    ): Boolean {
        val dm = resources.displayMetrics
        val path = Path().apply {
            moveTo(dm.widthPixels * startXRatio, dm.heightPixels * startYRatio)
            lineTo(dm.widthPixels * endXRatio, dm.heightPixels * endYRatio)
        }
                val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun tapAtBounds(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return false
        val path = Path().apply {
            moveTo(rect.exactCenterX(), rect.exactCenterY())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun clickByText(targetText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val query = targetText.trim()
        if (query.isEmpty()) return false
             val matches = root.findAccessibilityNodeInfosByText(query)
        for (node in matches) {
            if (clickNodeOrParent(node)) return true
        }
        val descNode = findNodeByContentDescription(root, query)
        if (descNode != null && clickNodeOrParent(descNode)) return true
        return false
    }

    fun clickAnyByText(targets: List<String>): Boolean {
        for (t in targets) {
            if (clickByText(t)) return true
        }
        return false
    }

    fun clickDelayed(targetText: String, delayMs: Long = 1500L) {
        mainHandler.postDelayed({ clickByText(targetText) }, delayMs)
    }

    fun clickAnyDelayed(targets: List<String>, delayMs: Long = 1800L) {
        mainHandler.postDelayed({ clickAnyByText(targets) }, delayMs)
    }
    fun typeInFocusedField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditable(root)
            ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun readScreenSummary(maxItems: Int = 20): String {
        val root = rootInActiveWindow ?: return ""
        val collected = mutableListOf<String>()
        collectVisibleLabels(root, collected, maxItems)
        return collected.joinToString(", ")
    }
        private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = current.parent
            depth++
        }
        return tapAtBounds(node)
    }

    private fun findNodeByContentDescription(
        node: AccessibilityNodeInfo,
        query: String
    ): AccessibilityNodeInfo? {
        val desc = node.contentDescription?.toString()
        if (!desc.isNullOrBlank() && desc.contains(query, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByContentDescription(child, query)
            if (found != null) return found
        }
        return null
    }
    private fun findFirstEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstEditable(child)
            if (found != null) return found
        }
        return null
    }

    private fun collectVisibleLabels(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        maxItems: Int
    ) {
        if (out.size >= maxItems) return
        val label = node.text?.toString()?.trim()
            ?.ifEmpty { node.contentDescription?.toString()?.trim() }
        if (!label.isNullOrBlank() && label.length <= 60 && !out.contains(label)) out.add(label)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectVisibleLabels(child, out, maxItems)
            if (out.size >= maxItems) return
        }
    }
}
```
