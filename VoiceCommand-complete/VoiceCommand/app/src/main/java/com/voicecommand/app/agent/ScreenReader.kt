package com.voicecommand.app.agent

import android.view.accessibility.AccessibilityNodeInfo

/** A snapshot together with the live nodes behind its ids. */
class Capture(val snapshot: ScreenSnapshot, val handles: Map<Int, AccessibilityNodeInfo>)

/** Flattens the accessibility tree into the few elements worth acting on or reading. */
object ScreenReader {

    private const val MAX_NODES = 150
    private const val MAX_DEPTH = 45
    private const val MAX_VISITS = 2_000
    private const val MAX_TEXT = 300

    fun read(root: AccessibilityNodeInfo, packageName: String, appLabel: String): Capture {
        val walk = Walk()
        walk.visit(root, depth = 0, absorbed = false)
        // One element mentioning a code makes digits anywhere on this screen suspect.
        val sensitive = walk.nodes.any { Redactor.mentionsCode("${it.label} ${it.value}") }
        val clean = walk.nodes.map {
            it.copy(
                label = Redactor.redact(it.label, sensitive),
                value = Redactor.redact(it.value, sensitive),
            )
        }
        return Capture(ScreenSnapshot(packageName, appLabel, clean, walk.truncated), walk.handles)
    }

    private class Walk {
        val nodes = mutableListOf<ScreenNode>()
        val handles = mutableMapOf<Int, AccessibilityNodeInfo>()
        var truncated = false
        private var visits = 0

        fun visit(node: AccessibilityNodeInfo, depth: Int, absorbed: Boolean) {
            if (depth > MAX_DEPTH || nodes.size >= MAX_NODES || ++visits > MAX_VISITS) {
                truncated = true
                return
            }
            var childrenAbsorbed = absorbed
            if (node.isVisibleToUser) {
                val tappable = node.isClickable || node.isLongClickable || node.isCheckable
                val role = when {
                    node.isEditable || node.isPassword -> Role.INPUT
                    node.isCheckable -> Role.TOGGLE
                    tappable -> Role.BUTTON
                    node.isScrollable -> Role.LIST
                    else -> Role.TEXT
                }
                val own = ownLabel(node)
                val label = when {
                    role == Role.INPUT -> node.hintText?.toString()
                        ?: node.contentDescription?.toString().orEmpty()
                    own.isEmpty() && tappable -> {
                        childrenAbsorbed = true
                        childLabels(node)
                    }
                    else -> own
                }.take(MAX_TEXT)
                val emit = role != Role.TEXT || (label.isNotBlank() && !absorbed)
                if (emit) {
                    val id = nodes.size + 1
                    val value = if (role == Role.INPUT && !node.isPassword && !node.isShowingHintText) {
                        node.text?.toString().orEmpty().take(MAX_TEXT)
                    } else {
                        ""
                    }
                    @Suppress("DEPRECATION")
                    val checked = if (node.isCheckable) node.isChecked else null
                    nodes += ScreenNode(
                        id = id,
                        role = role,
                        label = label,
                        viewId = node.viewIdResourceName.orEmpty(),
                        value = value,
                        clickable = tappable,
                        password = node.isPassword,
                        focused = node.isFocused,
                        checked = checked,
                    )
                    handles[id] = node
                }
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { visit(it, depth + 1, childrenAbsorbed) }
            }
        }

        private fun ownLabel(node: AccessibilityNodeInfo): String =
            (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)?.toString()?.trim().orEmpty()

        private fun childLabels(node: AccessibilityNodeInfo): String {
            val found = mutableListOf<String>()
            fun collect(current: AccessibilityNodeInfo, depth: Int) {
                if (found.size >= 4 || depth > 6) return
                for (index in 0 until current.childCount) {
                    val child = current.getChild(index) ?: continue
                    // A nested button names itself.
                    if (child.isClickable) continue
                    val text = ownLabel(child)
                    if (text.isNotEmpty() && found.size < 4) found += text
                    collect(child, depth + 1)
                }
            }
            collect(node, 0)
            return found.joinToString(" ")
        }
    }
}
