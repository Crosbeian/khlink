package vip.fengzhu.bridge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class AppDriverRow(
    val id: String, val name: String, val mode: String, val detail: String,
    val foreground: Boolean, val background: Boolean,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppDriverSettingsDialog(repository: BridgeRepository, computer: String?, computerName: String?,
    online: Boolean, claudeEnabled: Boolean, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<AppDriverRow>()) }
    var saving by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    suspend fun sync(app: String? = null, mode: String = "") {
        val ticket = ++generation
        try {
            val body = JSONObject()
            if (app != null) body.put("backend", app).put("mode", mode)
            val result = repository.mobileWorkbench(computer, if (app == null) "GET" else "POST", "/workbench/driver-settings", body)
            val data = JSONObject(result).getJSONObject("value").getJSONArray("apps")
            val fresh = List(data.length()) { index ->
                val r = data.getJSONObject(index)
                AppDriverRow(r.getString("id"), r.getString("name"), r.getString("preferred"), r.optString("detail"),
                    r.getBoolean("foreground"), r.getBoolean("background"))
            }
            if (generation == ticket) { rows = fresh; error = "" }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (generation == ticket) {
                val message = failure.localizedMessage.orEmpty()
                error = if ("仅支持在桌面端" in message || "404" in message) "Update the khLink connector on this PC." else message.ifBlank { "Could not load PC settings." }
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(computer, online, claudeEnabled, lifecycle) {
        if (online && computer != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (!saving) sync()
                delay(8000)
            }
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text("How apps run") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(computerName?.takeIf(String::isNotBlank) ?: "Current PC", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            Text("Foreground mode uses the app window on the PC. Background mode leaves your desktop free.", style = MaterialTheme.typography.bodySmall)
            when {
                computer == null -> Text("Choose a PC from the device list first.")
                !online -> Text("Reconnect to the PC to change these settings.")
                rows.isEmpty() && error.isEmpty() -> Text("Loading PC settings…")
            }
            rows.forEach { row ->
                HorizontalDivider()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(row.name, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (row.foreground) {
                        listOf("foreground" to "Foreground", "background" to "Background").forEach { (mode, label) ->
                            FilterChip(selected = row.mode == mode, enabled = online && !saving && (mode == "foreground" || row.background),
                                onClick = { if (mode != row.mode && !saving) {
                                    saving = true
                                    scope.launch { try { sync(row.id, mode) } finally { saving = false } }
                                } }, label = { Text(label) })
                        }
                    } else {
                        Text(if (row.mode == "background") "Background only" else "Foreground only", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (row.detail.isNotBlank()) Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!claudeEnabled) Text("Enable Claude remote control in Settings to manage Claude Code.", style = MaterialTheme.typography.bodySmall)
            if (online && error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = close) { Text(if (saving) "Saving…" else "Close") } })
}
