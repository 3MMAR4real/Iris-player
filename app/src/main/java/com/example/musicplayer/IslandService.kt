package com.example.musicplayer

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Exists only so the island can be drawn above the status bar: windows from "Display over other apps" sit
 * under it, and the status bar swallows taps there. It reads nothing on screen and handles no events.
 */
class IslandService : AccessibilityService() {
    override fun onServiceConnected() {
        Island.service = this
        Island.refresh(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Island.service = null
        Island.refresh(applicationContext)
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}
