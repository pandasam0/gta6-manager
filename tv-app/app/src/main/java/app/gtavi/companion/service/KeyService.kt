package app.gtavi.companion.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.gtavi.companion.AppState
import app.gtavi.companion.data.Store

/**
 * Receives remote-control key presses (even over the HDMI input) to toggle the "remaining for you" panel.
 * Must be enabled once in Settings > Accessibility. Reads only key codes, never screen content.
 */
class KeyService : AccessibilityService() {
    override fun onServiceConnected() {
        serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_UP) return false
        val store = Store(this)
        if (AppState.learnKey.value) {
            store.panelKey = event.keyCode; AppState.learnKey.value = false
            AppState.status.value = "تم تعيين الزر: " + KeyEvent.keyCodeToString(event.keyCode)
            return true
        }
        if (AppState.learnPauseKey.value) {
            store.pauseKey = event.keyCode; AppState.learnPauseKey.value = false
            AppState.status.value = "تم تعيين زر الإيقاف المؤقت: " + KeyEvent.keyCodeToString(event.keyCode)
            return true
        }
        if (AppState.learnReportKey.value) {
            store.reportKey = event.keyCode; AppState.learnReportKey.value = false
            AppState.status.value = "تم تعيين زر «ترجمة خاطئة»: " + KeyEvent.keyCodeToString(event.keyCode)
            return true
        }
        if (event.keyCode == store.reportKey && AppState.recentLines.value.isNotEmpty()) {
            // Opens the fix screen for the line on the TV; after saving it goes back to the game's input.
            startActivity(android.content.Intent(this, app.gtavi.companion.ui.CorrectionActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        if (event.keyCode == store.pauseKey) {
            AppState.translationPaused.value = !AppState.translationPaused.value
            AppState.status.value = if (AppState.translationPaused.value) "الترجمة متوقفة مؤقتًا" else "الترجمة تعمل"
            return true
        }
        if (event.keyCode == store.panelKey) { AppState.panelToggle.tryEmit(Unit); return true }
        return false
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
