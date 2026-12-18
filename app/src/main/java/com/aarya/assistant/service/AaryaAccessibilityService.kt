package com.aarya.assistant.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aarya.assistant.AaryaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Optional phone-wide Screen Agent service (sideloaded personal APK).
 * Automatically refuses to inspect or click inside blocked banking/UPI apps.
 */
class AaryaAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile
    private var currentPackage: String? = null

    @Volatile
    private var blockedPackages: Set<String> = emptySet()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val app = application as AaryaApp
        scope.launch {
            app.settingsStore.settings.collectLatest { settings ->
                blockedPackages = settings.blockedFinancePackages
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.let { currentPackage = it }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        scope.cancel()
        super.onDestroy()
    }

    private fun isSafeToAutomate(): Boolean {
        val pkg = currentPackage ?: return false
        return pkg !in blockedPackages
    }

    fun readVisibleLabels(limit: Int = 25): List<String> {
        if (!isSafeToAutomate()) return emptyList()
        val root = rootInActiveWindow ?: return emptyList()
        val results = mutableListOf<String>()
        collectLabels(root, results, limit)
        return results
    }

    fun clickByText(label: String): Boolean {
        if (!isSafeToAutomate()) return false
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(label) ?: return false
        val clickable = matches.firstOrNull { it.isClickable }
            ?: matches.firstOrNull()?.parent?.takeIf { it.isClickable }
            ?: return false
        return clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun collectLabels(node: AccessibilityNodeInfo?, out: MutableList<String>, limit: Int) {
        if (node == null || out.size >= limit) return
        val text = node.text?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        if (text != null && text !in out) {
            out += text
        }
        for (i in 0 until node.childCount) {
            collectLabels(node.getChild(i), out, limit)
            if (out.size >= limit) break
        }
    }

    companion object {
        @Volatile
        var instance: AaryaAccessibilityService? = null
            private set
    }
}
