package vip.fengzhu.bridge

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Global settings have their own page, with a fixed back button and grouped
 * controls. Thread model/permission settings remain in the thread itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSettingsScreen(
    account: AccountUiState?, v2: Boolean, scrollState: ScrollState,
    visibleAgents: Set<String>, agentOrder: List<String>, unit: TokenDisplayUnit, unitChanged: (TokenDisplayUnit) -> Unit,
    close: () -> Unit, agentSettings: () -> Unit, devices: () -> Unit, fetchedFiles: () -> Unit,
    update: () -> Unit, password: () -> Unit, markAllRead: () -> Unit, logout: () -> Unit,
    direct: () -> Unit, restoreServer: () -> Unit, piSettings: (() -> Unit)?,
    theme: () -> Unit, legal: () -> Unit, replayGuide: () -> Unit = {},
    claudeEnabled: Boolean = false, claudeNotice: () -> Unit = {}, disableClaude: () -> Unit = {},
    lightMode: Boolean = false, lightModeChanged: (Boolean) -> Unit = {},
    showPcLoad: Boolean = false, showPcLoadChanged: (Boolean) -> Unit = {},
    hideGroupedThreads: Boolean = false, hideGroupedThreadsChanged: (Boolean) -> Unit = {},
    claudeStatusline: ClaudeStatuslineState? = null, claudeStatuslineChanged: (Boolean) -> Unit = {},
    autoDownloadUpdates: Boolean = true, autoDownloadUpdatesChanged: (Boolean) -> Unit = {},
    computerScreen: ComputerScreenState? = null, computerOnline: Boolean = false, computerKeepAwakeChanged: (Boolean) -> Unit = {},
    tokenDashboard: () -> Unit = {}, appDrivers: () -> Unit = {},
    skyListen: Boolean = false, skyListenChanged: ((Boolean) -> Unit)? = null,
    skyCapture: Boolean = false, skyCaptureChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var membershipDetails by rememberSaveable { mutableStateOf(false) }
    var feedbackOpen by rememberSaveable { mutableStateOf(false) }
    val directMode = account?.effectiveSource == "direct"
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    fun restricted() = android.os.Build.VERSION.SDK_INT >= 28 &&
        context.getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted == true
    fun optimized() = context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == false
    var alerts by remember { mutableStateOf(context.eventAlerts()) }
    var backgroundRestricted by remember { mutableStateOf(restricted()) }
    var batteryOptimized by remember { mutableStateOf(optimized()) }
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                alerts = context.eventAlerts()
                backgroundRestricted = restricted()
                batteryOptimized = optimized()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Scaffold(topBar = {
                TopAppBar(title = { Column {
                    Text("Settings", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                    Text("Account, preferences and support", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), navigationIcon = {
                    IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Home") }
                })
            }, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    Column(Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize()
                        .verticalScroll(scrollState).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)) {
                        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))) {
                            Column(Modifier.fillMaxWidth().animateContentSize().padding(18.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatar(account?.displayName ?: "KH", account?.avatarUrl, 48)
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(account?.displayName ?: if (v2) "Loading account" else "My server", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(when {
                                            directMode -> "Direct QR · No relay"; account == null -> "Syncing account"
                                            account.traffic?.exhausted == true && account.effectiveSource == "free" -> "Account · Monthly allowance used up"
                                            account.canWrite && account.effectiveSource == "free" -> "Account · Free allowance"
                                            account.canWrite -> "Account · Remote actions available"; else -> "Account · Read only" },
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                // Traffic through the official server this month; direct
                                // links and self-hosted servers are never counted.
                                val traffic = account?.traffic
                                if (v2 && !directMode && traffic != null) TrafficCard(traffic, member = account.effectiveSource != "free")
                                val khlinkMembership = account?.memberships?.firstOrNull { it.product == "kh_link" }
                                if (v2 && !directMode && khlinkMembership != null) {
                                    TextButton({ membershipDetails = !membershipDetails }, Modifier.fillMaxWidth()) {
                                        Text(if (membershipDetails) "Hide membership details" else "Membership details", Modifier.weight(1f))
                                        Icon(if (membershipDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                                    }
                                    if (membershipDetails) MembershipLine("khLink VIP", membershipStateLabel(khlinkMembership.state), membershipExpiry(khlinkMembership.expiresAt))
                                }
                            }
                        }
                        SettingsGroup("Display and usage") {
                            SettingsEntry(
                                Icons.Default.BarChart,
                                "PC token usage",
                                "Trends, breakdowns, rankings, limits and activity for all agents",
                                tokenDashboard,
                            )
                            SettingsDivider()
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SettingsIcon(Icons.Default.BarChart)
                                    Column {
                                        Text("Token display unit", fontWeight = FontWeight.Medium)
                                        Text("Applies to all conversations", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(TokenDisplayUnit.TenThousands, TokenDisplayUnit.Millions).forEach { option ->
                                        val chosen = unit == option
                                        Surface(Modifier.weight(1f).heightIn(min = 52.dp).selectable(chosen, role = Role.RadioButton) { unitChanged(option) },
                                            shape = MaterialTheme.shapes.medium,
                                            color = if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceContainerHigh) {
                                            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                RadioButton(chosen, onClick = null)
                                                Column {
                                                    Text(option.label, fontWeight = FontWeight.SemiBold)
                                                    Text(if (option == TokenDisplayUnit.Millions) "Million tokens" else "10,000 tokens", style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                    }
                                }
                                Text("Preview · ${formatTokenDisplay(57_937_285, unit)} (exact totals in details)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            SettingsDivider()
                            SettingsSwitch(Icons.Default.Memory, "Show PC load",
                                if (showPcLoad) "On · Pull down at the top to see CPU, GPU and memory use." else "Off · Pull down to see the PC and usage limits.",
                                showPcLoad, showPcLoadChanged)
                            SettingsDivider()
                            SettingsSwitch(Icons.Default.Groups, "Hide chats in groups",
                                if (hideGroupedThreads) "On · Group chats no longer appear separately." else "Off · Group chats also appear in the chat list.",
                                hideGroupedThreads, hideGroupedThreadsChanged)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Palette, "Theme", KhThemeState.current.name, theme)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Autorenew, "Replay setup", "Theme, agents, notifications and battery", replayGuide)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Psychology, if (KhThemeState.current.chatLayout) "Display and order" else "Visible agents", visibleHomeAgents(visibleAgents, agentOrder).joinToString(" · ") { homeTabLabel(it, 4) }, agentSettings)
                        }
                        SettingsGroup("Connections and account") {
                            SettingsEntry(Icons.Default.Devices, "App behaviour", "Manage which PC apps run in the foreground or background.", appDrivers)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Psychology, "Claude remote control", if (claudeEnabled) "On · View usage tips" else "Off · Review before enabling", claudeNotice)
                            if (claudeEnabled) TextButton(disableClaude, Modifier.padding(horizontal = 12.dp)) { Text("Turn off Claude remote control") }
                            // Only offered by connectors that have the option.
                            if (claudeStatusline != null) {
                                SettingsDivider()
                                SettingsSwitch(Icons.Default.Speed, "Live Claude Code usage in terminal", claudeStatuslineSummary(claudeStatusline),
                                    claudeStatusline.enabled, claudeStatuslineChanged)
                            }
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Devices, "Linked devices", "Manage your PC and phone", devices)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.QrCodeScanner, "Direct pairing", "Scan the PC code to connect without the khLink relay.", direct)
                            if (directMode) { SettingsDivider(); SettingsEntry(Icons.Default.Autorenew, "Return to account", "Restore the saved session", restoreServer) }
                            if (v2 && !directMode) {
                                SettingsDivider()
                                SettingsEntry(Icons.Default.Autorenew, "Data allowance", "How the khLink relay counts data") {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PairingErrorMessage.MEMBERSHIP_URL)))
                                }
                            }
                            if (!v2) { SettingsDivider(); SettingsEntry(Icons.Default.Build, "Server password", "Change the password for this server", password) }
                        }
                        SettingsGroup("PC screen") {
                            if (!directMode && skyListenChanged != null) {
                                SettingsSwitch(Icons.Default.Mic, "Start listening on connection",
                                    "Authorised PCs only. Skydive can hear audio, see the screen and use your allowance. Mic helper stops Skydive when sharing ends if enabled.",
                                    skyListen, skyListenChanged)
                                SettingsDivider()
                            }
                            SettingsSwitch(Icons.Default.Videocam, "Allow Skydive screen capture", SKY_CAPTURE_SUMMARY,
                                skyCapture, skyCaptureChanged)
                            SettingsDivider()
                            SettingsSwitch(Icons.Default.Devices, "Keep PC awake", computerScreenSettingText(computerScreen, computerOnline),
                                computerScreen?.keepAwake == true, computerKeepAwakeChanged,
                                enabled = computerOnline && computerScreen?.supported == true)
                        }
                        SettingsGroup("Tasks and files") {
                            SettingsEntry(Icons.Default.NotificationsActive, "Task alerts", when (alerts) {
                                EventAlerts.APP_DISABLED -> "App notifications are off. Tap to enable."
                                EventAlerts.CHANNEL_DISABLED -> "Task and approval alerts are off. Tap to enable."
                                EventAlerts.SILENT -> "Silent alerts. Tap to change."
                                EventAlerts.ENABLED -> "On · Completions, questions and approvals"
                            }) { runCatching { context.startActivity(context.eventSettingsIntent(alerts)) } }
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Autorenew, "Background messages", when {
                                showPowerGuide && !batteryOptimized -> POWER_GUIDE
                                backgroundRestricted -> "Allow background activity in battery settings."
                                batteryOptimized -> "Battery optimisation may delay alerts. Tap to review."
                                else -> "Battery optimisation is off. Check auto-start and background activity if alerts are delayed."
                            }) {
                                val app = Uri.parse("package:${context.packageName}")
                                val details = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
                                runCatching {
                                    @Suppress("BatteryLife")
                                    context.startActivity(if (batteryOptimized && !backgroundRestricted)
                                        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app) else details)
                                }.onFailure { runCatching { context.startActivity(details) } }
                            }
                            SettingsDivider()
                            SettingsSwitch(Icons.Default.Speed, "Data saver",
                                if (lightMode) "On · Retrieve commands, tool output and screenshots on demand." else "Off · Sync all activity and screenshots.",
                                lightMode, lightModeChanged)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.DoneAll, "Mark all as read", "Clear unread indicators for current tasks", markAllRead)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Folder, "Files from PC", "View, save or remove downloaded files on your phone", fetchedFiles)
                            if (piSettings != null) { SettingsDivider(); SettingsEntry(Icons.Default.Settings, "Pi settings", "Provider, endpoint and model", piSettings) }
                        }
                        SettingsGroup("About and support") {
                            SettingsEntry(Icons.Default.Feedback, "Feedback", "Report a problem or suggestion with optional images") { feedbackOpen = true }
                            SettingsDivider()
                            SettingsEntry(Icons.Default.SystemUpdate, "Check for updates", "Version ${BuildConfig.VERSION_NAME}", update)
                            SettingsDivider()
                            SettingsSwitch(Icons.Default.Autorenew, "Download updates in background",
                                if (autoDownloadUpdates) "On · Download silently and notify me before installing." else "Off · Notify me before downloading.",
                                autoDownloadUpdates, autoDownloadUpdatesChanged)
                            SettingsDivider()
                            SettingsEntry(Icons.Default.Settings, "Privacy, terms and support", "Terms, data rights and connection help", legal)
                        }
                        TextButton(logout, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Icon(Icons.Default.Logout, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text("Sign out", color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
    if (feedbackOpen) FeedbackScreen { feedbackOpen = false }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(width = 3.dp, height = 14.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))) { Column(content = content) }
    }
}

@Composable
private fun SettingsDivider() = HorizontalDivider(Modifier.padding(start = 68.dp, end = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

@Composable
private fun SettingsIcon(icon: ImageVector) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SettingsSwitch(icon: ImageVector, title: String, subtitle: String, checked: Boolean, changed: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(enabled = enabled) { changed(!checked) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked, onCheckedChange = changed, enabled = enabled)
    }
}

internal fun computerScreenSettingText(state: ComputerScreenState?, online: Boolean): String = when {
    !online -> "PC offline. Connect to change this setting."
    state == null -> "Waiting for PC screen status"
    !state.supported -> "This PC does not support this feature."
    state.wakeError -> "Could not apply the setting. Check the PC connection."
    state.locked == null -> "Checking whether the PC is locked…"
    state.keepAwake && state.wakeActive == true -> "On · Keeps the display awake. Windows can still lock."
    state.keepAwake -> "Turning on. Waiting for PC confirmation."
    state.wakeActive == true -> "Turning off. Waiting for PC confirmation."
    else -> "Off · Turn on to prevent display timeout and sleep."
}

@Composable
private fun SettingsEntry(icon: ImageVector, title: String, subtitle: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = action).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

/** What the terminal quota option does, as the settings row's second line. */
internal fun claudeStatuslineSummary(state: ClaudeStatuslineState): String = when {
    state.error != null -> "Could not update Claude Code settings. ${state.error}"
    state.enabled && state.chained -> "On · Update usage after each terminal turn and keep the current status bar."
    state.enabled -> "On · Update usage after each terminal turn."
    else -> "Off · This affects terminal sessions only. The desktop app refreshes about every 15 minutes."
}

/** This month's traffic through the official server, and what happens at the limit. */
@Composable
private fun TrafficCard(traffic: TrafficUsage, member: Boolean) {
    // The quota month is a Beijing-time calendar month: format the reset in
    // that zone, or a phone set to UTC shows the 30th instead of the 1st.
    val resets = java.text.SimpleDateFormat("d MMM", java.util.Locale.UK)
        .apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai") }.format(java.util.Date(traffic.resetsAt))
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Monthly data", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(if (member || !traffic.free) "${formatTraffic(traffic.usedBytes)} used" else "${formatTraffic(traffic.usedBytes)} / ${formatTraffic(traffic.limitBytes)}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (!member && traffic.exhausted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
        if (!member && traffic.free) LinearProgressIndicator(progress = { traffic.fraction }, Modifier.fillMaxWidth(),
            color = if (traffic.exhausted || traffic.fraction >= 0.8f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Text(trafficExplanation(traffic, member, resets), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun trafficExplanation(traffic: TrafficUsage, hasUnlimitedAccess: Boolean, resets: String): String = when {
    hasUnlimitedAccess -> "Only traffic through the khLink relay counts. Direct and self-hosted connections are excluded."
    traffic.exhausted -> "Free data used up. Remote actions resume on $resets. Direct and self-hosted connections are unaffected."
    else -> "Relay allowance of ${formatTraffic(traffic.limitBytes)} per month. Resets on $resets. Direct and self-hosted traffic is excluded."
}

internal const val SKY_CAPTURE_SUMMARY =
    "Off by default. When enabled, screenshots, recordings and casting can include your shared PC screen. Turn it off when finished."
