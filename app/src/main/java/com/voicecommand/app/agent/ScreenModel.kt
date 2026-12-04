package com.voicecommand.app.agent

enum class Role { BUTTON, INPUT, TOGGLE, LIST, TEXT }

data class ScreenNode(
    val id: Int,
    val role: Role,
    val label: String,
    val viewId: String = "",
    val value: String = "",
    val clickable: Boolean = false,
    val password: Boolean = false,
    val focused: Boolean = false,
    val checked: Boolean? = null,
) {
    val fingerprint: String get() = "$role|$viewId|$label"
}

data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val nodes: List<ScreenNode>,
    val truncated: Boolean = false,
) {
    private companion object {
        const val HEADER_NODES = 5
    }

    fun node(id: Int): ScreenNode? = nodes.firstOrNull { it.id == id }

    /** Finds the same element in a newer snapshot; ambiguous changes return null. */
    fun locate(original: ScreenNode, previous: ScreenSnapshot): ScreenNode? {
        val before = previous.nodes.filter { it.fingerprint == original.fingerprint }
        val now = nodes.filter { it.fingerprint == original.fingerprint }
        if (before.size != now.size) return null
        return now.getOrNull(before.indexOfFirst { it.id == original.id })
    }

    /** What must stay unchanged while the user is looking at a confirmation: header and drafts. */
    fun contextSignature(): String {
        val header = nodes.filter { it.role != Role.INPUT }.take(HEADER_NODES).joinToString("|") { it.label }
        val drafts = nodes.filter { it.role == Role.INPUT }.joinToString("|") { it.value }
        return "$packageName#$header#$drafts"
    }

    /** Best match for a spoken element name; exact beats partial, tappable beats plain text. */
    fun findByName(name: String): ScreenNode? {
        val wanted = TextNorm.phrase(name)
        if (wanted.isEmpty()) return null
        val ranked = nodes.sortedByDescending { it.clickable }
        return ranked.firstOrNull { TextNorm.phrase(it.label) == wanted }
            ?: ranked.firstOrNull { " ${TextNorm.phrase(it.label)} ".contains(" $wanted ") }
            ?: ranked.firstOrNull { wanted.length >= 3 && TextNorm.phrase(it.label).contains(wanted) }
    }

    fun inputTarget(): ScreenNode? {
        val inputs = nodes.filter { it.role == Role.INPUT && !it.password }
        return inputs.firstOrNull { it.focused } ?: inputs.firstOrNull()
    }

    fun readableText(limit: Int = 600): String =
        nodes.filter { !it.password }
            .map { it.value.ifBlank { it.label }.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(". ")
            .take(limit)

    /** Compact listing for the language model in module 4. */
    fun describe(): String = buildString {
        appendLine("app: $appLabel ($packageName)")
        nodes.forEach { node ->
            append('[').append(node.id).append("] ").append(node.role.name.lowercase())
            append(" \"").append(node.label.replace('"', '\'').replace('\n', ' ')).append('"')
            if (node.value.isNotEmpty()) {
                append(" value=\"").append(node.value.replace('"', '\'').replace('\n', ' ')).append('"')
            }
            node.checked?.let { append(if (it) " on" else " off") }
            if (node.password) append(" password")
            appendLine()
        }
        if (truncated) appendLine("(more elements not shown)")
    }
}
