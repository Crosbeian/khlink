package vip.fengzhu.bridge

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun CodexDriverDialog(repository: BridgeRepository, thread: ThreadSummary, close: () -> Unit) {
    val choices = listOf("auto" to "Use PC settings", "background" to "Run in the background", "foreground" to "Use the Codex desktop window")
    var selected by remember { mutableStateOf("") }
    var effective by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun sync(mode: String? = null): Boolean {
        val route = "/workbench/threads/${Uri.encode(thread.id)}/settings"
        return try {
            val raw = if (mode == null) {
                repository.mobileWorkbench(thread.connectorId, "GET", "$route?driver=1", JSONObject())
            } else {
                repository.mobileWorkbench(thread.connectorId, "POST", route, JSONObject().put("driverMode", mode))
            }
            val result = JSONObject(raw).getJSONObject("value")
            val stored = result.optString("driverMode")
            val resolved = result.optString("effectiveDriverMode")
            check(choices.any { it.first == stored } && resolved in setOf("foreground", "background")) {
                "Update khLink on your PC to change how Codex runs."
            }
            check(mode == null || mode == stored) { "The PC has not confirmed the change. Reopen these settings to check." }
            selected = stored
            effective = resolved
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.localizedMessage ?: "Could not load PC settings."
            false
        }
    }

    LaunchedEffect(thread.connectorId, thread.id) { sync() }
    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Text("How Codex runs") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (selected.isEmpty() && error.isEmpty()) Text("Loading PC settings…")
                if (selected.isNotEmpty()) {
                    Text("This chat uses " + if (effective == "background") "background mode." else "the desktop window.")
                    Column(Modifier.selectableGroup()) {
                        choices.forEach { (mode, label) ->
                            Row(Modifier.fillMaxWidth().selectable(selected == mode, enabled = !saving,
                                role = Role.RadioButton, onClick = {
                                    if (mode == selected) close() else {
                                        saving = true
                                        error = ""
                                        scope.launch {
                                            try { if (sync(mode)) close() } finally { saving = false }
                                        }
                                    }
                                }).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected == mode, onClick = null, enabled = !saving)
                                Text(label, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = close, enabled = !saving) { Text(if (saving) "Saving…" else "Close") } },
    )
}
