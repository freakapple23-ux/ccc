package com.coffee.app
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class Blocker : AccessibilityService() {
    private var last = 0L
    private val ids = listOf("com.instagram.android:id/clips_viewer_view_pager", "com.google.android.youtube:id/reel_recycler")
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        if (!prefs().getBoolean("block", true) || System.currentTimeMillis() - last < 1500) return
        if (ids.any { id -> root.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser } }) {
            last = System.currentTimeMillis()
            performGlobalAction(GLOBAL_ACTION_BACK)
            Toast.makeText(this, "Coffee blocked short videos", Toast.LENGTH_SHORT).show()
        }
    }
    override fun onInterrupt() {}
}
