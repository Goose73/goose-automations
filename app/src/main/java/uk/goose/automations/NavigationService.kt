package uk.goose.automations

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/** Only system navigation actions; never reads the screen or simulates taps. */
class NavigationService: AccessibilityService() {
    companion object { @Volatile var active: NavigationService? = null; private set }
    override fun onServiceConnected() { active=this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { if(active===this) active=null; super.onDestroy() }
}
