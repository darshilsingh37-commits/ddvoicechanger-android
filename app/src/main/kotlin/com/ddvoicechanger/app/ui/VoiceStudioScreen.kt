package com.ddvoicechanger.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ddvoicechanger.app.audio.OutputRouteMode
import com.ddvoicechanger.app.audio.VoiceEngineController
import com.ddvoicechanger.app.audio.VoiceForegroundService
import com.ddvoicechanger.app.audio.VoiceMode
import com.ddvoicechanger.app.audio.VoiceUiState
import kotlin.math.roundToInt

private val BgDark = Color(0xFF0A0E1A)
private val CardBg = Color(0xFF111827)
private val CardBorder = Color(0x22FFFFFF)
private val AccentBlue = Color(0xFF3B82F6)
private val AccentPink = Color(0xFFEC4899)
private val AccentGreen = Color(0xFF22C55E)
private val AccentRed = Color(0xFFEF4444)
private val AccentAmber = Color(0xFFF59E0B)
private val TextMuted = Color(0xFF94A3B8)

@Composable
fun VoiceStudioScreen() {
    val ctx = LocalContext.current
    val state by VoiceEngineController.state.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        VoiceEngineController.init(ctx)
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micOk) {
            VoiceForegroundService.startLiveService(ctx)
        } else {
            Toast.makeText(ctx, "Microphone permission is needed to transform voice", Toast.LENGTH_LONG).show()
        }
    }

    val recordPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            VoiceForegroundService.startVoiceNoteService(ctx)
        } else {
            Toast.makeText(ctx, "Microphone permission required to record", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestPermissionsAndStartLive() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (state.autoCallPromptEnabled &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
        }
        if (needed.isEmpty()) {
            VoiceForegroundService.startLiveService(ctx)
        } else {
            permLauncher.launch(needed.toTypedArray())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0F172A), BgDark, Color(0xFF070A12))
                )
            )
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            StudioHeader(
                state = state,
                onToggleLive = {
                    if (state.isLiveActive) {
                        VoiceForegroundService.stopServiceAndEngine(ctx)
                    } else {
                        requestPermissionsAndStartLive()
                    }
                },
            )

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = Color.White,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Voice Studio", fontWeight = FontWeight.SemiBold) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("WhatsApp & Calls", fontWeight = FontWeight.SemiBold) },
                )
            }

            if (selectedTab == 0) {
                StudioTabContent(
                    state = state,
                    onToggleRecord = {
                        if (state.isRecordingNote) {
                            VoiceEngineController.stopVoiceNoteRecording(stopEngineIfSilent = !state.isLiveActive || state.routeMode == OutputRouteMode.QUIET_RECORD)
                        } else {
                            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                VoiceForegroundService.startVoiceNoteService(ctx)
                            } else {
                                recordPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    onShareNote = {
                        val intent = VoiceEngineController.buildShareVoiceNoteIntent(ctx)
                        if (intent != null) {
                            ctx.startActivity(Intent.createChooser(intent, "Send Voice Note to WhatsApp / Chat"))
                        }
                    },
                    onActivateCall = { requestPermissionsAndStartLive() },
                )
            } else {
                CallsGuideTab()
            }
        }
    }
}

@Composable
private fun StudioHeader(state: VoiceUiState, onToggleLive: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        shape = RoundedCornerShape(16.dp),
        color = CardBg,
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "ddvoicechanger",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (state.isLiveActive) AccentGreen else TextMuted)
                        )
                        Text(
                            state.statusText,
                            color = TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF1E293B),
                ) {
                    Text(
                        if (state.isLiveActive) "DSP: ${"%.1f".format(state.procMs)} ms" else "48 kHz · Ready",
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            Button(
                onClick = onToggleLive,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isLiveActive) AccentRed else AccentBlue
                ),
            ) {
                Text(
                    if (state.isLiveActive) "■ Stop & Restore Clean Mic" else "▶ Start Voice Changer",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioTabContent(
    state: VoiceUiState,
    onToggleRecord: () -> Unit,
    onShareNote: () -> Unit,
    onActivateCall: () -> Unit,
) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedVisibility(visible = state.callPromptPending) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF172554),
                border = BorderStroke(1.dp, AccentBlue),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Call Active on Clean Mic · Activate ${state.mode.title}?",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onActivateCall,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Activate Live", color = Color.White, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { VoiceEngineController.dismissCallPrompt(ctx) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Keep Clean Mic", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (state.errorText != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF450A0A),
                border = BorderStroke(1.dp, AccentRed),
            ) {
                Text(
                    state.errorText,
                    color = Color(0xFFFECACA),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (state.routeMode == OutputRouteMode.MONITOR_HEADSET && !state.hasHeadsetOrUsbConnected) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF422006),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.6f)),
            ) {
                Text(
                    "Plug wired earphones or switch Route to 'Silent / Voice Note Only' so speakers do not echo into the mic.",
                    color = Color(0xFFFDE68A),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        // 2x2 Voice Preset Cards
        val modes = VoiceMode.entries
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoicePresetCard(modes[0], state.mode == modes[0], Modifier.weight(1f)) {
                    VoiceEngineController.selectMode(modes[0])
                }
                VoicePresetCard(modes[1], state.mode == modes[1], Modifier.weight(1f)) {
                    VoiceEngineController.selectMode(modes[1])
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoicePresetCard(modes[2], state.mode == modes[2], Modifier.weight(1f)) {
                    VoiceEngineController.selectMode(modes[2])
                }
                VoicePresetCard(modes[3], state.mode == modes[3], Modifier.weight(1f)) {
                    VoiceEngineController.selectMode(modes[3])
                }
            }
        }

        // Voice Tuning Card + Reset to Defaults
        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("VOICE TUNING", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { VoiceEngineController.resetDefaults() }) {
                    Text("↺ Reset to Defaults", color = AccentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            TuningSliderRow(
                label = "Pitch Shift",
                value = state.pitchSt,
                range = -12f..16f,
                display = "${if (state.pitchSt >= 0) "+" else ""}${"%.1f".format(state.pitchSt)} st",
                onChange = { VoiceEngineController.updateTuning(pitchSt = (it * 2f).roundToInt() / 2f) },
            )
            TuningSliderRow(
                label = "Formant / Tilt",
                value = state.formantSt,
                range = -6f..6f,
                display = "${if (state.formantSt >= 0) "+" else ""}${"%.1f".format(state.formantSt)} st",
                onChange = { VoiceEngineController.updateTuning(formantSt = (it * 2f).roundToInt() / 2f) },
            )
            TuningSliderRow(
                label = "Noise Gate",
                value = state.gateDb,
                range = -65f..-25f,
                display = "${state.gateDb.roundToInt()} dB",
                onChange = { VoiceEngineController.updateTuning(gateDb = it.roundToInt().toFloat()) },
            )
        }

        // Live Audio Monitor & Spectrum Card
        StudioCard {
            Text("LIVE AUDIO MONITOR", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF060913))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                state.spectrumBars.forEach { bar ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((6f + bar * 38f).dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        if (state.mode == VoiceMode.INDIAN_FEMALE) AccentPink else AccentBlue,
                                        Color(0xFF6366F1),
                                    )
                                )
                            )
                    )
                }
            }
            DbMeterRow("Mic In", state.micInDb, AccentBlue)
            DbMeterRow("Voice Out", state.voiceOutDb, AccentGreen)
        }

        // 1-Tap WhatsApp / Chat Voice Note Card
        StudioCard {
            Text("VOICE NOTE · SHARE TO WHATSAPP / TELEGRAM / DISCORD", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onToggleRecord,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isRecordingNote) AccentRed else Color(0xFF1E293B)
                    ),
                ) {
                    Text(
                        if (state.isRecordingNote) "■ Stop Recording" else "● Record Voice Note",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (state.hasRecordedNote) {
                    OutlinedButton(
                        onClick = { VoiceEngineController.togglePreviewPlayback() },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            if (state.isPlayingNote) "■ Stop" else "▶ ${"%.1f".format(state.recordedDurationSec)}s",
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            if (state.hasRecordedNote) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onShareNote,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                    ) {
                        Text("Share to WhatsApp / Chats", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { VoiceEngineController.deleteRecordedNote() },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Clear", color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        }

        // Routing & Call Automation Card
        StudioCard {
            Text("ROUTING & CALL AUTOMATION", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutputRouteMode.entries.forEach { r ->
                    FilterChip(
                        selected = state.routeMode == r,
                        onClick = { VoiceEngineController.setRouteMode(r) },
                        label = { Text(r.label, fontSize = 11.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentBlue.copy(alpha = 0.25f),
                            selectedLabelColor = Color.White,
                            labelColor = TextMuted,
                        ),
                    )
                }
            }
            ToggleRow("Hear Transformed Output (Monitor)", state.monitorEnabled) {
                VoiceEngineController.setMonitorEnabled(it)
            }
            ToggleRow("Call-Aware Prompt (Auto-restore on hangup)", state.autoCallPromptEnabled) {
                VoiceEngineController.setAutoCallPrompt(it)
            }
            ToggleRow("Keep Running in Background", state.keepAliveInBackground) {
                VoiceEngineController.setKeepAliveInBackground(it)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun VoicePresetCard(
    mode: VoiceMode,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val activeAccent = if (mode == VoiceMode.INDIAN_FEMALE) AccentPink else AccentBlue
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (active) activeAccent.copy(alpha = 0.16f) else CardBg,
        border = BorderStroke(
            width = if (active) 1.5.dp else 1.dp,
            color = if (active) activeAccent else CardBorder,
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = activeAccent.copy(alpha = 0.18f),
            ) {
                Text(
                    mode.badge,
                    color = if (mode == VoiceMode.INDIAN_FEMALE) Color(0xFFFBCFE8) else Color(0xFF93C5FD),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(mode.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(mode.description, color = TextMuted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2)
        }
    }
}

@Composable
private fun StudioCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CardBg,
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
private fun TuningSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, fontSize = 13.sp)
            Text(display, color = Color(0xFFCBD5E1), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AccentBlue,
                activeTrackColor = AccentBlue,
                inactiveTrackColor = Color(0xFF1E293B),
            ),
        )
    }
}

@Composable
private fun DbMeterRow(label: String, db: Float, color: Color) {
    val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.width(64.dp))
        LinearProgressIndicator(
            progress = { norm },
            modifier = Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = color,
            trackColor = Color(0xFF1E293B),
        )
        Text("${db.roundToInt()} dB", color = Color(0xFFCBD5E1), fontSize = 11.sp, modifier = Modifier.width(44.dp))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color(0xFFE2E8F0), fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CallsGuideTab() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StudioCard {
            Text("1. WhatsApp, Telegram & Discord Voice Notes", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "Tap 'Record Voice Note' in Voice Studio using any voice (Indian Female, Deep Bass Male, Broadcast), preview it, and tap 'Share to WhatsApp / Chats' to send directly in 1 tap.",
                color = TextMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )
        }
        StudioCard {
            Text("2. Live Phone, WhatsApp & Discord Calls", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "Stock unrooted Android does not allow apps to replace another app's internal microphone stream cleanly. For real-time live calls:\n" +
                    "• USB-C / TRRS Loopback Adapter: Choose 'Headset / USB-C Loopback' and route the adapter output to your calling headset.\n" +
                    "• External / Second-Device Call: Switch Route Mode to 'Speakerphone (External Call)' when calling on a nearby phone/PC.\n" +
                    "• Windows Virtual Cable (100% Automatic): For internal desktop WhatsApp, Discord & Phone Link calls, use the PC ddvoicechanger app.",
                color = TextMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )
        }
        StudioCard {
            Text("3. Clean Mic Guarantee", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "Whenever you tap 'Stop & Restore Clean Mic' or hang up a call, ddvoicechanger releases AudioRecord/AudioTrack and restores Android AudioManager.MODE_NORMAL so normal calls always hear your natural voice.",
                color = TextMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )
        }
    }
}
