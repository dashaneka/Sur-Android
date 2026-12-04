package io.github.rajnish.sur.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import io.github.rajnish.sur.playback.SurAudioConfig
import io.github.rajnish.sur.playback.SurAutoEqParser
import io.github.rajnish.sur.playback.SurCrossfeedMode
import io.github.rajnish.sur.playback.SurLiveSignalInfo
import io.github.rajnish.sur.playback.SurMasteringDspProcessor
import io.github.rajnish.sur.playback.SurOutputRouteInfo
import io.github.rajnish.sur.playback.SurParametricFilter
import io.github.rajnish.sur.playback.SurSoundProfile
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun AudioStudioSheetContent(
    config: SurAudioConfig,
    signalInfo: SurLiveSignalInfo,
    outputRoute: SurOutputRouteInfo,
    codecBadge: String,
    bitrateKbps: Int,
    accent: Color,
    onSelectProfile: (SurSoundProfile) -> Unit,
    onSetBand: (Int, Float) -> Unit,
    onApplyPreset: (String, List<Float>, List<SurParametricFilter>, Float) -> Unit,
    onImportAutoEq: (String, String) -> Boolean,
    onResetEq: () -> Unit,
    onSetStereoWidth: (Float) -> Unit,
    onSetCrossfeed: (SurCrossfeedMode) -> Unit,
    onToggleLoudnessNorm: () -> Unit,
    onToggleBitPerfectUsb: () -> Unit,
    onToggleAnalogWarmth: () -> Unit,
) {
    val view = LocalView.current
    var showImportDialog by remember { mutableStateOf(false) }

    val effectiveBands = remember(config) { config.effectiveBandsDb() }
    val isPureBypass = config.profile == SurSoundProfile.OFF

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Title Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Sur Audio Studio",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = config.autoEqName?.takeIf { config.profile == SurSoundProfile.CUSTOM }
                        ?.let { "AutoEQ: $it" }
                        ?: config.profile.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
            ) {
                Text(
                    text = if (signalInfo.isDspBypassed) "BIT-EXACT" else "64-BIT DSP",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        // 1. Live Hardware Signal Path Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B1B28),
            border = BorderStroke(
                1.dp,
                if (outputRoute.isBitPerfectActive) Color(0xFF4ADE80).copy(alpha = 0.50f)
                else Color.White.copy(alpha = 0.08f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (outputRoute.isBitPerfectActive) Color(0xFF4ADE80).copy(alpha = 0.16f)
                            else accent.copy(alpha = 0.16f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val routeIcon = when {
                        outputRoute.isUsbDacConnected -> Icons.Rounded.Usb
                        outputRoute.isBluetooth -> Icons.Rounded.BluetoothAudio
                        outputRoute.isWiredHeadphones -> Icons.Rounded.Headphones
                        else -> Icons.Rounded.Speaker
                    }
                    Icon(
                        routeIcon,
                        contentDescription = null,
                        tint = if (outputRoute.isBitPerfectActive) Color(0xFF4ADE80) else accent,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = outputRoute.deviceName,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (outputRoute.isBitPerfectActive) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF4ADE80).copy(alpha = 0.18f),
                            ) {
                                Text(
                                    text = "USB BIT-PERFECT",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF4ADE80),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val srKhz = String.format(Locale.US, "%.1f kHz", signalInfo.sampleRateHz / 1000f)
                    val codecText = buildString {
                        val badge = codecBadge.ifBlank { "PCM" }
                        append(badge)
                        if (bitrateKbps > 0) append(" ${bitrateKbps}k")
                        append(" · ")
                        append(srKhz)
                        append(" · ")
                        append(if (signalInfo.isFloatPipeline) "32-bit Float" else "16-bit PCM")
                    }
                    Text(
                        text = codecText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 2. Sound Signatures Strip
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SOUND SIGNATURE",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                letterSpacing = 1.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SurSoundProfile.entries.forEach { prof ->
                    val selected = config.profile == prof
                    FilterChip(
                        selected = selected,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onSelectProfile(prof)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0xFF1B1B28),
                            labelColor = Color(0xFFC5C2D6),
                            selectedContainerColor = accent.copy(alpha = 0.22f),
                            selectedLabelColor = accent,
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (selected) accent.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.10f),
                        ),
                        label = {
                            Text(
                                text = prof.label,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
        }

        // 3. 10-Band Studio Parametric Equalizer Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B1B28),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (config.hasActiveParametricFilters) {
                                "SURGICAL PEQ · ${config.parametricFilters.size} FILTERS"
                            } else {
                                "10-BAND STUDIO EQ"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            letterSpacing = 1.sp,
                        )
                    }
                    TextButton(
                        onClick = { showImportDialog = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp), tint = accent)
                        Spacer(Modifier.width(4.dp))
                        Text("Paste AutoEQ", fontSize = 12.sp, color = accent, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onResetEq()
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.65f))
                        Spacer(Modifier.width(3.dp))
                        Text("Flat", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                    }
                }

                // Exact 64-point mathematical complex transfer function (20 Hz - 20 kHz)
                val responseCurve = remember(config, signalInfo.sampleRateHz) {
                    SurMasteringDspProcessor.computeResponseCurveDb(
                        config = config,
                        sampleRate = signalInfo.sampleRateHz,
                        points = 64,
                    )
                }
                EqCurveGraph(
                    curveDb = responseCurve,
                    accent = if (isPureBypass) Color.White.copy(alpha = 0.35f) else accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(70.dp),
                )

                // 10 Draggable Vertical Studio Faders
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (i in 0 until 10) {
                        val db = effectiveBands[i]
                        VerticalEqFader(
                            label = SurAutoEqParser.BAND_LABELS[i],
                            gainDb = db,
                            accent = if (isPureBypass) Color.White.copy(alpha = 0.35f) else accent,
                            onChange = { newDb -> onSetBand(i, newDb) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Quick AutoEQ Headphone Presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SurAutoEqParser.BUILTIN_PRESETS.forEach { preset ->
                        val activePreset = config.profile == SurSoundProfile.CUSTOM && config.autoEqName == preset.name
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (activePreset) accent.copy(alpha = 0.22f) else Color(0xFF12121B),
                            border = BorderStroke(
                                1.dp,
                                if (activePreset) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f),
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onApplyPreset(
                                        preset.name,
                                        preset.bandsDb,
                                        preset.parametricFilters,
                                        preset.preampDb,
                                    )
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (activePreset) accent else Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = preset.name,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (activePreset) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (activePreset) accent else Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Soundstage & Acoustic Mastering Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B1B28),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "SOUNDSTAGE & MASTERING",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    letterSpacing = 1.sp,
                )

                // Bass-Safe M/S Stereo Width
                Column {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bass-Safe Soundstage Width", color = Color.White, fontWeight = FontWeight.Medium)
                            Text(
                                "Expands stereo air above 160 Hz · keeps sub-bass locked center",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${(config.effectiveStereoWidth() * 100f).roundToInt()}%",
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Slider(
                        value = config.stereoWidth,
                        onValueChange = onSetStereoWidth,
                        enabled = !isPureBypass,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.14f),
                        ),
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                // Acoustic Headphone Crossfeed
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Headphone Crossfeed", color = Color.White, fontWeight = FontWeight.Medium)
                        Text(
                            "Natural 700 Hz studio monitor imaging",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SurCrossfeedMode.entries.forEach { mode ->
                            val selected = config.effectiveCrossfeed() == mode
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (selected) accent.copy(alpha = 0.22f) else Color(0xFF12121B),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f),
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable(enabled = !isPureBypass) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        onSetCrossfeed(mode)
                                    },
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                // EBU R128 Loudness Normalization
                val studioSwitchColors = surSwitchColors(accent)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("EBU R128 Loudness Leveling", color = Color.White, fontWeight = FontWeight.Medium)
                        Text(
                            "Consistent -14 LUFS volume without squashing dynamics",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = config.loudnessNorm,
                        onCheckedChange = { onToggleLoudnessNorm() },
                        colors = studioSwitchColors,
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                // True-Peak Soft-Knee Limiter
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("True-Peak Soft Limiter", color = Color.White, fontWeight = FontWeight.Medium)
                        Text(
                            "Zero digital clipping at -0.3 dBFS with analog warmth",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = config.analogWarmth,
                        enabled = !isPureBypass,
                        onCheckedChange = { onToggleAnalogWarmth() },
                        colors = studioSwitchColors,
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bit-Perfect USB-C DAC", color = Color.White, fontWeight = FontWeight.Medium)
                            Text(
                                "Bypasses Android mixer when a wired USB DAC is plugged in",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = config.bitPerfectUsb,
                            onCheckedChange = { onToggleBitPerfectUsb() },
                            colors = studioSwitchColors,
                        )
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var nameInput by remember { mutableStateOf("") }
        var textInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = Color(0xFF161622),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE0DDEA),
            title = { Text("Import AutoEQ / Wavelet Preset", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Paste any GraphicEQ or Equalizer APO / Peace parametric preset from autoeq.app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        label = { Text("Headphone name (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        minLines = 3,
                        maxLines = 5,
                        label = { Text("GraphicEQ: 20 -1.2; 31 0.8; …") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (onImportAutoEq(nameInput, textInput)) {
                            showImportDialog = false
                        }
                    },
                ) {
                    Text("Apply", color = accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun EqCurveGraph(
    curveDb: FloatArray,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF10101A)),
    ) {
        val w = size.width
        val h = size.height
        val padX = 12f
        val padY = 8f
        val midY = h / 2f
        val spanY = h / 2f - padY

        // +6 dB, 0 dB, -6 dB studio reference grid lines
        drawLine(
            color = Color.White.copy(alpha = 0.05f),
            start = Offset(padX, midY - spanY * 0.5f),
            end = Offset(w - padX, midY - spanY * 0.5f),
            strokeWidth = 1f,
        )
        drawLine(
            color = Color.White.copy(alpha = 0.14f),
            start = Offset(padX, midY),
            end = Offset(w - padX, midY),
            strokeWidth = 1.2f,
        )
        drawLine(
            color = Color.White.copy(alpha = 0.05f),
            start = Offset(padX, midY + spanY * 0.5f),
            end = Offset(w - padX, midY + spanY * 0.5f),
            strokeWidth = 1f,
        )

        val n = curveDb.size.coerceAtLeast(2)
        val stepX = (w - padX * 2f) / (n - 1)
        val pts = Array(n) { i ->
            val norm = (curveDb[i].coerceIn(-12f, 12f) / 12f)
            val x = padX + i * stepX
            val y = midY - norm * spanY
            Offset(x, y)
        }

        val strokePath = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until n) {
                lineTo(pts[i].x, pts[i].y)
            }
        }

        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(pts.last().x, midY)
            lineTo(pts.first().x, midY)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.04f)),
            ),
        )
        drawPath(
            path = strokePath,
            color = accent,
            style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun VerticalEqFader(
    label: String,
    gainDb: Float,
    accent: Color,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dbText = remember(gainDb) {
        val rounded = (gainDb * 2f).roundToInt() / 2f
        when {
            rounded > 0.05f -> "+${if (rounded % 1f == 0f) rounded.toInt() else rounded}"
            rounded < -0.05f -> "${if (rounded % 1f == 0f) rounded.toInt() else rounded}"
            else -> "0"
        }
    }

    Column(
        modifier = modifier.fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = dbText,
            fontSize = 9.5.sp,
            color = if (gainDb != 0f) accent else Color.White.copy(alpha = 0.45f),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val frac = (1f - (change.position.y / h)).coerceIn(0f, 1f)
                        val rawDb = (frac * 24f) - 12f
                        val snapped = (rawDb * 2f).roundToInt() / 2f // 0.5 dB studio detents
                        onChange(snapped.coerceIn(-12f, 12f))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val pad = 8f
                val trackTop = pad
                val trackBot = size.height - pad
                val midY = (trackTop + trackBot) / 2f
                val norm = (gainDb.coerceIn(-12f, 12f) + 12f) / 24f
                val thumbY = trackBot - norm * (trackBot - trackTop)

                // Track background
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(cx, trackTop),
                    end = Offset(cx, trackBot),
                    strokeWidth = 5f,
                    cap = StrokeCap.Round,
                )
                // Active fill from 0 dB center to thumb
                drawLine(
                    color = accent,
                    start = Offset(cx, midY),
                    end = Offset(cx, thumbY),
                    strokeWidth = 5.5f,
                    cap = StrokeCap.Round,
                )
                // Thumb glow + dot
                drawCircle(color = accent.copy(alpha = 0.28f), radius = 11f, center = Offset(cx, thumbY))
                drawCircle(color = Color.White, radius = 5.5f, center = Offset(cx, thumbY))
            }
        }

        Text(
            text = label,
            fontSize = 9.5.sp,
            color = Color.White.copy(alpha = 0.62f),
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}
