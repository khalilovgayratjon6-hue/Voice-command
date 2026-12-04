package com.voicecommand.app.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.voicecommand.app.core.OverlayGate
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Performs an already-approved action. It makes no safety decisions of its own. */
class ActionExecutor(private val service: AccessibilityService) {

    suspend fun onNode(action: AgentAction.OnNode, node: AccessibilityNodeInfo): Boolean {
        if (!node.refresh()) return false
        return when (action) {
            is AgentAction.Tap -> node.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                press(node, TAP_MS)
            is AgentAction.LongPress -> node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) ||
                press(node, LONG_PRESS_MS)
            is AgentAction.TypeText -> {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val arguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, action.text)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
            }
            is AgentAction.PressEnter ->
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
    }

    suspend fun scroll(down: Boolean, capture: Capture): Boolean {
        val direction = if (down) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val scrollable = capture.handles.values.firstOrNull { it.isScrollable }
        if (scrollable?.performAction(direction) == true) return true
        val screen = service.resources.displayMetrics
        val x = screen.widthPixels / 2f
        val low = screen.heightPixels * 0.72f
        val high = screen.heightPixels * 0.32f
        return gesture(x, if (down) low else high, x, if (down) high else low, SWIPE_MS)
    }

    fun global(action: Int): Boolean = service.performGlobalAction(action)

    fun open(packageName: String): Boolean {
        val intent = service.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return try {
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    private suspend fun press(node: AccessibilityNodeInfo, duration: Long): Boolean {
        val bounds = Rect().also(node::getBoundsInScreen)
        if (bounds.isEmpty || bounds.centerX() < 0 || bounds.centerY() < 0) return false
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        return gesture(x, y, x, y, duration)
    }

    private suspend fun gesture(fromX: Float, fromY: Float, toX: Float, toY: Float, duration: Long): Boolean {
        val path = Path().apply {
            moveTo(fromX, fromY)
            if (fromX != toX || fromY != toY) lineTo(toX, toY)
        }
        val description = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        OverlayGate.gesturing.value = true
        return try {
            delay(OVERLAY_CLEAR_MS)
            dispatch(description, duration)
        } finally {
            OverlayGate.gesturing.value = false
        }
    }

    private suspend fun dispatch(description: GestureDescription, duration: Long): Boolean =
        withTimeoutOrNull(duration + 3_000) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                val callback = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
                if (!service.dispatchGesture(description, callback, null)) continuation.resume(false)
            }
        } == true

    private companion object {
        const val TAP_MS = 60L
        const val LONG_PRESS_MS = 700L
        const val SWIPE_MS = 300L
        const val OVERLAY_CLEAR_MS = 120L
    }
}
