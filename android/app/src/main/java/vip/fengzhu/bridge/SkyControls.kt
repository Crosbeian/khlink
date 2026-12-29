package vip.fengzhu.bridge

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ScreenShare
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos

// Only the draw phase subscribes to these amplitudes. A new stream starts
// with a new envelope. Screen decoding and the rest of the UI stay independent.
internal class SkyMeter {
    var levels by mutableStateOf(FloatArray(21))
        private set
    fun push(level: Float) {
        val old = levels
        val next = FloatArray(old.size)
        old.copyInto(next, endIndex = old.lastIndex, startIndex = 0, destinationOffset = 1)
        next[0] = maxOf(level.coerceIn(0f, 1f), old[0] * .72f)
        levels = next
    }
}

private val sea = Color(0xFF67E5CD)
private val night = Color(0xFF11273B)
internal val skyPanelShape = RoundedCornerShape(22.dp)

internal enum class SkyEntryStyle { Rail, Chat, Compact }

@Composable
internal fun SkyListEntry(style: SkyEntryStyle, active: Boolean, enabled: Boolean, open: () -> Unit) {
    val palette = KhThemeState.current.palette
    val rail = style == SkyEntryStyle.Rail
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val label = style == SkyEntryStyle.Chat && fontScale <= 1.15f
    val tint = if (active) palette.accent else if (rail) palette.muted else palette.ink
    Box(Modifier.size(if (label) 96.dp else 48.dp, 48.dp)
        .clip(RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = open)
        .semantics {
            contentDescription = SkyStrings.desktop
            if (active) stateDescription = SkyStrings.sharingHint
        }, contentAlignment = Alignment.Center) {
        val glyph: @Composable () -> Unit = {
            Icon(Icons.AutoMirrored.Filled.ScreenShare, null, Modifier.size(if (label) 18.dp else 21.dp), tint = tint)
        }
        if (rail || style == SkyEntryStyle.Compact) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                glyph()
                if (fontScale <= 1.15f) Text("Skydive", color = tint, fontSize = 10.sp, lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                glyph()
                if (label) Text("Skydive", color = tint, fontSize = 13.sp, lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        if (active) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 5.dp)
            .size(7.dp).background(Color(0xFF16AD86), CircleShape))
    }
}

// Only the button handles input. Everything around it belongs to the current
// chat or list. Store fractions so moving the keyboard can't strand it offscreen.
@Composable
internal fun SkyRestoreButton(position: MutableState<Offset>, microphone: Boolean,
    streaming: Boolean, restore: () -> Unit) {
    var current by position
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(10f).safeDrawingPadding().imePadding().padding(10.dp)) {
        val size = 52.dp
        val pixels = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
        val width = (constraints.maxWidth - pixels).coerceAtLeast(1)
        val height = (constraints.maxHeight - pixels).coerceAtLeast(1)
        Box(Modifier.offset { IntOffset((current.x * width).roundToInt(), (current.y * height).roundToInt()) }
            .size(size).shadow(6.dp, CircleShape).clip(CircleShape).background(night)
            .pointerInput(width, height) {
                detectDragGestures { change, delta ->
                    change.consume()
                    current = Offset((current.x + delta.x / width).coerceIn(0f, 1f),
                        (current.y + delta.y / height).coerceIn(0f, 1f))
                }
            }
            .clickable(role = Role.Button, onClick = restore)
            .semantics {
                contentDescription = SkyStrings.restore
                stateDescription = when {
                    streaming -> SkyStrings.transmitting
                    microphone -> SkyStrings.connectingVoice
                    else -> SkyStrings.sharing
                }
            }, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.DesktopWindows, null, Modifier.size(24.dp), tint = Color.White)
            Box(Modifier.align(Alignment.BottomEnd).padding(5.dp)
                .size(if (microphone) 19.dp else 11.dp).background(night, CircleShape)
                .padding(1.5.dp).background(if (microphone && !streaming) Color(0xFFFFC365) else sea, CircleShape),
                contentAlignment = Alignment.Center) {
                if (microphone) Icon(Icons.Default.Mic, null, Modifier.size(13.dp), tint = night)
            }
        }
    }
}

@Composable
internal fun SkyHeader(name: String, connected: Boolean, pending: Boolean, close: () -> Unit, end: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 3.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = close) {
            if (connected) Icon(Icons.Default.RadioButtonChecked, SkyStrings.minimise, Modifier.size(23.dp))
            else Icon(Icons.Default.Close, SkyStrings.close, Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text("Skydive", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.45).sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (connected) {
                    Box(Modifier.size(6.dp).background(if (c.surface.luminance() < .4f) sea else Color(0xFF0C946E), CircleShape))
                    Spacer(Modifier.width(6.dp))
                }
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = c.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (connected || pending) TextButton(end, colors = ButtonDefaults.textButtonColors(contentColor = c.error),
            contentPadding = PaddingValues(horizontal = 10.dp)) {
            Icon(Icons.Default.StopCircle, null, Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (connected) SkyStrings.stopSharing else SkyStrings.cancelConnection, fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkyMetrics(viaAccount: Boolean, frameMs: Long, seconds: Int) {
    val c = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable fun Stat(icon: ImageVector, text: String) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(14.dp), tint = c.onSurfaceVariant)
                Spacer(Modifier.width(5.dp))
                Text(text, fontSize = 12.sp, color = c.onSurfaceVariant, maxLines = 1)
            }
        }
        Stat(Icons.Default.SignalCellularAlt, if (viaAccount) SkyStrings.relay else SkyStrings.direct)
        Stat(Icons.Default.Image, SkyStrings.latency(frameMs))
        if (seconds > 0) Stat(Icons.Default.Timer, SkyStrings.timeLeft(seconds))
        else Stat(Icons.Default.LightMode, SkyStrings.awake)
    }
}

@Composable
private fun VoiceGlyph(meter: SkyMeter, live: Boolean, pending: Boolean, enabled: Boolean) {
    val c = MaterialTheme.colorScheme
    val pulse = if (live) rememberInfiniteTransition(label = SkyStrings.microphone).animateFloat(
        0f, 1f, infiniteRepeatable(tween(1650, easing = FastOutSlowInEasing)), label = SkyStrings.pulse) else null
    Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
        if (live) Canvas(Modifier.fillMaxSize()) {
            val phase = pulse?.value ?: 0f
            val amp = meter.levels[0]
            drawCircle(sea.copy(alpha = .32f * (1f - phase)), radius = size.width * (.34f + phase * .16f))
            drawCircle(sea.copy(alpha = .20f), radius = size.width * (.36f + .11f * amp))
        }
        if (pending) CircularProgressIndicator(Modifier.size(38.dp), color = c.primary, strokeWidth = 2.dp)
        Box(Modifier.size(34.dp).background(when {
            live -> sea
            enabled -> c.primary.copy(alpha = .12f)
            else -> c.onSurface.copy(alpha = .06f)
        }, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (enabled) Icons.Default.Mic else Icons.Default.MicOff, null, Modifier.size(20.dp),
                tint = when { live -> night; enabled -> c.primary; else -> c.onSurfaceVariant })
        }
    }
}

@Composable
private fun VoiceWave(meter: SkyMeter, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = SkyStrings.volume)
    val phase = transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween(2100, easing = LinearEasing)), label = SkyStrings.wave)
    Canvas(modifier) {
        val levels = meter.levels
        val width = size.width / levels.size
        val brush = Brush.horizontalGradient(listOf(Color(0xFF7BCBFF), sea))
        for (i in levels.indices) {
            val x = size.width - (i + .5f) * width
            val idle = .5f + .5f * cos((phase.value * 2 * PI - i * .42)).toFloat()
            val bar = size.height * (.035f + .054f * idle + levels[i] * .37f)
            drawLine(brush, Offset(x, center.y - bar), Offset(x, center.y + bar),
                width.coerceAtMost(6.dp.toPx()) * .58f, StrokeCap.Round, alpha = 1f - .025f * i)
        }
    }
}

@Composable
internal fun SkyVoiceDock(ready: Boolean, talking: Boolean, live: Boolean, meter: SkyMeter,
    note: String, onToggle: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, retry: Int = 0) {
    val c = MaterialTheme.colorScheme
    val active = talking && live
    val ink = if (active) Color.White else c.onSurface
    val shape = if (compact) RoundedCornerShape(30.dp) else skyPanelShape
    val base = if (active) Modifier.background(Brush.horizontalGradient(listOf(night, Color(0xFF103B48))))
        else Modifier.background(if (ready) c.primary.copy(alpha = .085f).compositeOver(c.surface) else c.surfaceContainer)
    Row(modifier.clip(shape).then(base).padding(start = 6.dp, end = 12.dp, top = if (compact) 4.dp else 10.dp,
        bottom = if (compact) 4.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        VoiceGlyph(meter, active, talking && !live, ready || talking)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(when {
                active -> SkyStrings.listening
                talking && retry > 0 -> SkyStrings.reconnecting(retry)
                talking -> SkyStrings.connecting
                ready -> SkyStrings.voice
                else -> SkyStrings.voiceOff
            }, color = ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (active) VoiceWave(meter, Modifier.fillMaxWidth().height(if (compact) 15.dp else 23.dp))
            else if (!compact && (!ready || retry > 0 || talking)) Text(if (retry > 0) SkyStrings.repeat else note,
                color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (ready || talking) {
            val label = when { active -> SkyStrings.stopVoice; retry > 0 -> SkyStrings.cancelRetry; talking -> SkyStrings.cancelVoice; else -> SkyStrings.startVoice }
            Box(Modifier.heightIn(min = 48.dp).semantics { contentDescription = label }
                .clip(CircleShape).clickable(role = Role.Button, onClick = onToggle), contentAlignment = Alignment.Center) {
                Row(Modifier.background(if (active) Color.White.copy(alpha = .13f) else c.primary, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (active) {
                        Icon(Icons.Default.MicOff, null, Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(if (active) SkyStrings.stopVoice else if (talking) SkyStrings.cancel else SkyStrings.startVoice,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (active) Color.White else c.onPrimary)
                }
            }
        }
    }
}
