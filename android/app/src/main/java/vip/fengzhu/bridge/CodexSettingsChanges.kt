package vip.fengzhu.bridge

/** Only the settings the person changed should be sent to Codex Desktop. */
internal data class CodexSettingsChanges(
    val model: String? = null,
    val effort: String? = null,
    val serviceTier: String? = null,
    val clearTier: Boolean = false,
    val permissionMode: String? = null,
    val collaborationMode: String? = null,
) {
    fun isEmpty() = model == null && effort == null && serviceTier == null && !clearTier &&
        permissionMode == null && collaborationMode == null
}

private fun normalizedCodexTier(value: String?): String? = value?.lowercase()?.takeUnless {
    it in setOf("", "default", "standard", "auto")
}?.let { if (it == "priority") "fast" else it }

/** Codex's own policy names, in the words of the sheet. */
internal fun codexApprovalPolicyLabel(policy: String?): String? = when (policy) {
    null, "" -> null
    "untrusted" -> "操作前先询问"
    "on-request" -> "需要时询问"
    "on-failure" -> "出错时询问"
    "never" -> "不询问"
    else -> policy
}

internal fun codexSettingsChanges(
    current: ThreadSettings,
    model: String?,
    effort: String?,
    tier: String?,
    permissionMode: String,
    collaborationMode: String,
    permissionPicked: Boolean = false,
): CodexSettingsChanges {
    val oldTier = normalizedCodexTier(current.serviceTier)
    val newTier = normalizedCodexTier(tier)
    return CodexSettingsChanges(
        model = model?.takeIf { it.isNotBlank() && it != current.model },
        effort = effort?.takeIf { it.isNotBlank() && it != current.effort },
        serviceTier = newTier?.takeIf { it != oldTier },
        clearTier = newTier == null && oldTier != null,
        // Tapping the mode already shown is a choice too: it is how a task whose
        // recorded permission cannot be restored gets a known one again.
        permissionMode = permissionMode.takeIf { permissionPicked || it != current.permissionMode },
        collaborationMode = collaborationMode.takeIf {
            it != current.desiredCollaborationMode || current.modeSyncState == "failed"
        },
    )
}
