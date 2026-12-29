package vip.fengzhu.bridge

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable private fun accountClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    return now
}

@Composable internal fun ClaudeConsentDialog(accept: () -> Unit, decline: () -> Unit) {
    AlertDialog(onDismissRequest = decline, title = { Text("Enable Claude remote control?") }, text = { Text(CLAUDE_REMOTE_NOTICE, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(accept) { Text("I understand, enable") } }, dismissButton = { TextButton(decline) { Text("Not now") } })
}
@Composable internal fun ClaudeDisabledPanel(enable: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Claude remote control is off", style = MaterialTheme.typography.titleMedium)
        Text("Read the notice before deciding whether to enable it.", style = MaterialTheme.typography.bodyMedium)
        Button(enable) { Text("Review notice") }
    }
}
private fun quotaText(value: AgentQuotaWindow?): String {
    if (value == null) return "Unavailable"
    val prefix = if (value.estimated) "Estimated left" else if (value.historical) "Last recorded" else "Left"
    val number = if (value.remaining % 1.0 == 0.0) value.remaining.toInt().toString() else String.format(Locale.ROOT, "%.1f", value.remaining)
    return "$prefix $number%"
}
private fun accountTime(at: Long) = SimpleDateFormat("d MMM HH:mm", Locale.UK).format(Date(at))
@Composable internal fun AgentAccountsButton(state: AgentAccountsState?, open: () -> Unit) {
    IconButton(open, Modifier.size(48.dp).semantics {
        contentDescription = "Switch account"
        stateDescription = if (state?.switching == true) state.operation?.message ?: "Switching accounts" else state?.active?.name ?: "View PC accounts"
    }) {
        if (state?.switching == true) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(Icons.Default.SwapHoriz, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable private fun CompactAgentProfile(profile: AgentAccountProfile, backend: String, canSwitch: Boolean, switch: () -> Unit) {
    val windows = listOf("5 hours" to profile.fiveHour, "Weekly" to profile.week).filter { it.second != null || backend == "claude" }
    val observations = windows.mapNotNull { it.second?.observedAt?.takeIf { at -> at > 0 } }.distinct()
    val commonObservation = observations.singleOrNull()?.takeIf { at -> windows.all { it.second?.observedAt == at } }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (profile.active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)) else null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(profile.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (profile.active) "Active" else if (profile.running) "Open" else "Closed", style = MaterialTheme.typography.labelSmall,
                    color = if (profile.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                if (backend == "claude" && !profile.active) TextButton(switch, enabled = canSwitch, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Switch") }
            }
            if (windows.isEmpty()) Text("No usage data yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                windows.forEach { (label, quota) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(quotaText(quota), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Start)
                        }
                        val reset = quota?.let { q -> q.resetsAt?.let { if (q.estimated) "Reset pending confirmation" else "Resets ${accountTime(it)}" } ?: "Reset time unknown" } ?: "Reset time unknown"
                        val inlineObservation = windows.size == 1 && quota != null && quota.observedAt > 0
                        Text(reset + if (inlineObservation) " · Updated ${accountTime(quota!!.observedAt)}" else "",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!inlineObservation && commonObservation == null && quota != null && quota.observedAt > 0) Text("Updated ${accountTime(quota.observedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (windows.size > 1) commonObservation?.let { Text("Updated ${accountTime(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable internal fun AgentAccountsDialog(vm: BridgeViewModel, backend: String, close: () -> Unit) {
    val states by vm.agentAccounts.collectAsState()
    val state = states[backend]?.displayAt(accountClock())
    val readErrors by vm.accountReadErrors.collectAsState()
    val connection by vm.connection.collectAsState()
    var target by remember { mutableStateOf<AgentAccountProfile?>(null) }
    var operation by remember { mutableStateOf("switch") }
    val pending by vm.accountRequestPending.collectAsState()
    val busy = state?.switching == true || pending
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
      Surface(Modifier.padding(horizontal = 20.dp).widthIn(max = 440.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.heightIn(max = 520.dp)) {
          Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(if (backend == "codex") "Codex accounts" else "Claude accounts", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
              if (backend == "codex") Text("Read only", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              IconButton(close) { Icon(Icons.Default.Close, "Close account panel", Modifier.size(20.dp)) }
          }
          Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (backend == "codex") Text("Your phone uses the default account. You can only view the other accounts.", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (readErrors[backend] != null) Text(readErrors.getValue(backend), color = MaterialTheme.colorScheme.error)
            if (state == null && readErrors[backend] == null) Text("Loading PC accounts…")
            if (state != null && (!state.configured || state.profiles.isEmpty())) Text("Set up your accounts in khLink on the PC. Use a version that supports mobile account access.")
            state?.operation?.takeIf { it.busy || it.phase == "failed" || it.blockers.isNotEmpty() || it.recovery.isNotEmpty() }?.let { op ->
                Text((if (op.busy && op.origin == "desktop") "On the PC · " else "") + op.message, color = if (op.phase == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                op.blockers.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if ("repair" in op.recovery && !pending && connection == ConnectionState.Online && backend == "claude") TextButton({ target = state.profiles.firstOrNull { it.id == op.from }; operation = "repair" }) { Text("Restore previous account link") }
                if (!busy && connection == ConnectionState.Online && backend == "claude") Row {
                    if ("reopen" in op.recovery) TextButton({ target = state.active; operation = "reopen" }) { Text("Reopen Claude") }
                    if ("switch_back" in op.recovery) TextButton({ target = state.profiles.firstOrNull { it.id == op.from }; operation = "switch" }) { Text("Switch back") }
                }
            }
            state?.profiles?.forEach { profile ->
                CompactAgentProfile(profile, backend, !busy && connection == ConnectionState.Online) { target = profile; operation = "switch" }
            }
          }
          Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("Accounts · ${state?.profiles?.size ?: 0}", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              TextButton({ vm.refreshAgentAccounts(backend) }, enabled = connection == ConnectionState.Online) { Icon(Icons.Default.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Refresh") }
          }
        }
      }
    }
    target?.let { profile -> AlertDialog(onDismissRequest = { target = null }, title = { Text(if (operation == "repair") "Restore previous account link" else if (operation == "reopen") "Reopen Claude" else "Switch to ${profile.name}") },
        text = { Text(if (operation == "repair") "Once Claude and its helpers have closed, khLink will restore the previous account link and try to reopen Claude. It will not force any process to close." else if (operation == "reopen") "Reopen Claude on your PC with the current account." else "Finish all tasks first. Claude will close on your PC and reopen with the selected account. You cannot send messages while it restarts.") },
        confirmButton = { TextButton({ vm.switchAgentAccount(profile.id, operation); target = null }, enabled = !pending && (!busy || operation == "repair")) { Text("Confirm and continue") } },
        dismissButton = { TextButton({ target = null }) { Text("Cancel") } }) }
}
