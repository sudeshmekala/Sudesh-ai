package com.example.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.control.ControlCapabilitiesStatus
import com.example.engine.AssistantSessionState
import com.example.model.AssistantToolType
import com.example.model.PlannedToolStep
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTeach
import com.example.ui.theme.CoralStop
import com.example.ui.theme.CoralStopContainer
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.SlateCanvas
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceBorder
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoiceListeningState

@Composable
fun TopTelemetryBar(
    isBusy: Boolean,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = SlateSurface,
        tonalElevation = 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier =
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(CyanElectric.copy(alpha = 0.35f), CyanContainer)
                                )
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.TouchApp,
                        contentDescription = null,
                        tint = CyanElectric,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Text(
                        text =
                            if (isBusy) "Running live step loop…"
                            else stringResource(R.string.tagline_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBusy) CyanElectric else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Button(
                onClick = onStopClick,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = CoralStop,
                        contentColor = TextPrimary,
                    ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier =
                    Modifier.minimumInteractiveComponentSize()
                        .testTag("stop_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.StopCircle,
                    contentDescription = stringResource(R.string.stop_button_cd),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.stop_button_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun StageRoadmapStrip(modifier: Modifier = Modifier) {
    val stages =
        listOf(
            "Stage 1: Typed + Vision" to true,
            "Stage 2: Screen Control" to true,
            "Stage 3: Voice" to true,
            "Stage 4: Overlay" to true,
        )
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stages.forEach { (label, active) ->
            Surface(
                color = if (active) CyanContainer else SlateSurface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, if (active) CyanElectric else SlateSurfaceBorder),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) CyanElectric else TextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun DeviceSetupCard(
    capabilities: ControlCapabilitiesStatus,
    overlayPermissionGranted: Boolean,
    overlayActive: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(1.dp, SlateSurfaceBorder),
        modifier = modifier.fillMaxWidth().testTag("device_setup_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Tablet Control, Capture & Floating Overlay",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    label =
                        if (capabilities.accessibilityEnabled) "Accessibility: Ready"
                        else "Accessibility: Off",
                    active = capabilities.accessibilityEnabled,
                    modifier = Modifier.testTag("accessibility_status_pill"),
                )
                StatusPill(
                    label =
                        when {
                            capabilities.mediaProjectionActive -> "Screen Capture: Active"
                            capabilities.canCaptureScreen -> "Capture: Accessibility Fallback"
                            else -> "Screen Capture: Off"
                        },
                    active = capabilities.canCaptureScreen,
                    modifier = Modifier.testTag("capture_status_pill"),
                )
                StatusPill(
                    label =
                        when {
                            overlayActive -> "Overlay: Active"
                            overlayPermissionGranted -> "Overlay: Ready"
                            else -> "Overlay: Needs Permission"
                        },
                    active = overlayActive || overlayPermissionGranted,
                    modifier = Modifier.testTag("overlay_status_pill"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = onOpenAccessibilitySettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier =
                        Modifier.weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("enable_accessibility_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccessibilityNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text =
                            if (capabilities.accessibilityEnabled) "Accessibility Settings"
                            else stringResource(R.string.enable_accessibility_button),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (capabilities.mediaProjectionActive) {
                    OutlinedButton(
                        onClick = onStopCapture,
                        border = BorderStroke(1.dp, CoralStop),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralStop),
                        shape = RoundedCornerShape(12.dp),
                        modifier =
                            Modifier.weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("stop_capture_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.StopCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.stop_capture_button))
                    }
                } else {
                    Button(
                        onClick = onStartCapture,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = CyanContainer,
                                contentColor = CyanElectric,
                            ),
                        shape = RoundedCornerShape(12.dp),
                        modifier =
                            Modifier.weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("start_capture_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CastConnected,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.start_capture_button),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Button(
                onClick = onToggleOverlay,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor =
                            if (overlayActive) CoralStopContainer else AmberContainer,
                        contentColor = if (overlayActive) CoralStop else AmberTeach,
                    ),
                shape = RoundedCornerShape(12.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_overlay_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text =
                        when {
                            overlayActive -> stringResource(R.string.stop_overlay_button)
                            overlayPermissionGranted -> stringResource(R.string.start_overlay_button)
                            else -> stringResource(R.string.enable_overlay_button)
                        },
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (!capabilities.accessibilityEnabled && capabilities.androidSdkInt >= Build.VERSION_CODES.TIRAMISU) {
                Surface(
                    color = AmberContainer,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, AmberTeach.copy(alpha = 0.6f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = AmberTeach,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Android 13+ Sideload Tip",
                                style = MaterialTheme.typography.labelLarge,
                                color = AmberTeach,
                            )
                        }
                        Text(
                            text =
                                "If TabPilot is greyed out in Accessibility after installing the APK, open App Info, tap the 3-dot menu (⋮) in the top right, and tap \"Allow restricted settings\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                        OutlinedButton(
                            onClick = onOpenAppInfo,
                            shape = RoundedCornerShape(10.dp),
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .testTag("open_app_info_button"),
                        ) {
                            Text(stringResource(R.string.open_app_info_button))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (active) EmeraldContainer else SlateSurfaceElevated,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, if (active) EmeraldSafe else SlateSurfaceBorder),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) EmeraldSafe else TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun HeroTelemetryBanner(modifier: Modifier = Modifier) {
    Card(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, SlateSurfaceBorder),
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(112.dp)) {
            Image(
                painter = painterResource(id = R.drawable.img_tablet_pilot_hero_1797397881991),
                contentDescription = "TabPilot workspace visual banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    SlateCanvas.copy(alpha = 0.90f),
                                    SlateCanvas.copy(alpha = 0.55f),
                                )
                            )
                        )
            )
            Column(
                modifier = Modifier.align(Alignment.CenterStart).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Stage 4: Floating Overlay & Teach Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = CyanElectric,
                )
                Text(
                    text =
                        "Launch the floating bubble to voice or type commands over any app, see on-screen Teach highlights, and stop anytime.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandComposerCard(
    commandText: String,
    preferTeachMode: Boolean,
    attachedScreenshot: Bitmap?,
    screenshotError: String?,
    voiceState: VoiceListeningState,
    voiceStatusNotice: String?,
    isBusy: Boolean,
    canControlLive: Boolean,
    onCommandTextChanged: (String) -> Unit,
    onQuickPromptSelected: (String) -> Unit,
    onToggleTeachMode: (Boolean) -> Unit,
    onAttachScreenshotClick: () -> Unit,
    onClearScreenshotClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onSubmitClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val quickPrompts =
        listOf(
            "Open Calculator and tap 7",
            "Go Home and swipe to the next screen",
            "Show me how to turn on Wi-Fi hotspot",
            "Delete all old downloads",
        )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(1.dp, SlateSurfaceBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.command_input_label),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )

            OutlinedTextField(
                value = commandText,
                onValueChange = onCommandTextChanged,
                placeholder = {
                    Text(
                        text = stringResource(R.string.command_input_hint),
                        color = TextSecondary,
                    )
                },
                minLines = 2,
                maxLines = 4,
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanElectric,
                        unfocusedBorderColor = SlateSurfaceBorder,
                        focusedContainerColor = SlateSurfaceElevated,
                        unfocusedContainerColor = SlateSurfaceElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                modifier = Modifier.fillMaxWidth().testTag("command_input"),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                quickPrompts.forEachIndexed { idx, prompt ->
                    AssistChip(
                        onClick = { onQuickPromptSelected(prompt) },
                        label = {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors =
                            AssistChipDefaults.assistChipColors(
                                containerColor = SlateSurfaceElevated,
                                labelColor = TextSecondary,
                            ),
                        border = BorderStroke(1.dp, SlateSurfaceBorder),
                        modifier = Modifier.testTag("quick_prompt_$idx"),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.School,
                        contentDescription = null,
                        tint = AmberTeach,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.teach_mode_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
                Switch(
                    checked = preferTeachMode,
                    onCheckedChange = onToggleTeachMode,
                    modifier = Modifier.testTag("teach_mode_switch"),
                )
            }

            if (voiceState is VoiceListeningState.Listening) {
                Surface(
                    color = CyanContainer,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, CyanElectric),
                    modifier = Modifier.fillMaxWidth().testTag("voice_listening_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = CyanElectric,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text =
                                if (voiceState.partialTranscript.isBlank()) {
                                    "Listening… speak a command or say \"Stop\""
                                } else {
                                    "Heard: \"${voiceState.partialTranscript}\""
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                    }
                }
            } else if (voiceState is VoiceListeningState.Error) {
                Text(
                    text = voiceState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmberTeach,
                )
            } else if (!voiceStatusNotice.isNullOrBlank()) {
                Text(
                    text = voiceStatusNotice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmberTeach,
                )
            }

            if (screenshotError != null) {
                Text(
                    text = screenshotError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CoralStop,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isListening = voiceState is VoiceListeningState.Listening
                FilledTonalButton(
                    onClick = onVoiceClick,
                    shape = RoundedCornerShape(12.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor =
                                if (isListening) CoralStopContainer else CyanContainer,
                            contentColor = if (isListening) CoralStop else CyanElectric,
                        ),
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .testTag("voice_mic_button"),
                ) {
                    Icon(
                        imageVector =
                            if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = stringResource(R.string.voice_mic_cd),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text =
                            if (isListening) stringResource(R.string.voice_mic_listening)
                            else stringResource(R.string.voice_mic_label)
                    )
                }

                FilledTonalButton(
                    onClick = onAttachScreenshotClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .testTag("attach_screenshot_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text =
                            if (attachedScreenshot == null) {
                                stringResource(R.string.attach_screen_button)
                            } else {
                                "Image"
                            }
                    )
                }

                if (attachedScreenshot != null) {
                    OutlinedButton(
                        onClick = onClearScreenshotClick,
                        shape = RoundedCornerShape(12.dp),
                        modifier =
                            Modifier.minimumInteractiveComponentSize()
                                .testTag("clear_screen_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = onSubmitClick,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = CyanElectric,
                            contentColor = SlateCanvas,
                        ),
                    shape = RoundedCornerShape(14.dp),
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .testTag("run_command_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text =
                            when {
                                isBusy -> "Redirect"
                                canControlLive && attachedScreenshot == null ->
                                    stringResource(R.string.run_command_button)
                                else -> "Plan Preview"
                            },
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun SessionResultCard(
    sessionState: AssistantSessionState,
    attachedScreenshot: Bitmap?,
    onApproveConfirmation: () -> Unit,
    onSkipConfirmation: () -> Unit,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = sessionState !is AssistantSessionState.Idle || attachedScreenshot != null
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = SlateSurface),
            border = BorderStroke(1.dp, SlateSurfaceBorder),
            modifier = modifier.fillMaxWidth().testTag("session_result_card"),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (sessionState) {
                    is AssistantSessionState.Idle -> {
                        Text(
                            text =
                                "Screenshot attached (${attachedScreenshot?.width}x${attachedScreenshot?.height}). Enter a command above to preview.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }

                    is AssistantSessionState.Observing -> {
                        BusyStateRow(
                            title = "Capturing screen (Step ${sessionState.stepNumber})…",
                            subtitle = sessionState.goal,
                        )
                    }

                    is AssistantSessionState.Planning -> {
                        BusyStateRow(
                            title = "Analyzing screen & planning step ${sessionState.stepNumber}…",
                            subtitle = sessionState.goal,
                        )
                    }

                    is AssistantSessionState.Executing -> {
                        BusyStateRow(
                            title =
                                "Executing ${sessionState.step.tool.wireName} on ${sessionState.step.targetLabel}…",
                            subtitle = sessionState.step.summary,
                        )
                    }

                    is AssistantSessionState.AwaitingConfirmation -> {
                        Surface(
                            color = AmberContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, AmberTeach),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.WarningAmber,
                                        contentDescription = null,
                                        tint = AmberTeach,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text =
                                            "Safety Confirmation Required (${sessionState.category.name})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AmberTeach,
                                    )
                                }
                                Text(
                                    text = sessionState.prompt,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextPrimary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = onApproveConfirmation,
                                        colors =
                                            ButtonDefaults.buttonColors(
                                                containerColor = EmeraldSafe,
                                                contentColor = SlateCanvas,
                                            ),
                                        modifier =
                                            Modifier.minimumInteractiveComponentSize()
                                                .testTag("confirm_allow_button"),
                                    ) {
                                        Text(stringResource(R.string.confirm_allow_button))
                                    }
                                    OutlinedButton(
                                        onClick = onSkipConfirmation,
                                        modifier =
                                            Modifier.minimumInteractiveComponentSize()
                                                .testTag("confirm_skip_button"),
                                    ) {
                                        Text(stringResource(R.string.confirm_skip_button))
                                    }
                                    OutlinedButton(
                                        onClick = onStopClick,
                                        border = BorderStroke(1.dp, CoralStop),
                                        colors =
                                            ButtonDefaults.outlinedButtonColors(
                                                contentColor = CoralStop
                                            ),
                                        modifier =
                                            Modifier.minimumInteractiveComponentSize()
                                                .testTag("confirm_stop_button"),
                                    ) {
                                        Text(stringResource(R.string.confirm_stop_button))
                                    }
                                }
                            }
                        }
                    }

                    is AssistantSessionState.StepPlanned -> {
                        val step = sessionState.step
                        val isTeach = step.tool == AssistantToolType.HIGHLIGHT_TEACH
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector =
                                    if (isTeach) Icons.Filled.School else Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (isTeach) AmberTeach else EmeraldSafe,
                            )
                            Text(
                                text =
                                    if (isTeach) step.teachTitle ?: "Teach Mode Guidance"
                                    else "Step ${sessionState.stepNumber}: ${step.tool.wireName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isTeach) AmberTeach else EmeraldSafe,
                            )
                        }
                        Text(
                            text = step.teachHint ?: step.summary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                        )
                        Surface(
                            color = SlateSurfaceElevated,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text =
                                        "Target: ${step.targetLabel}" +
                                            if (step.normX != null && step.normY != null) {
                                                "  •  Coords (${step.normX}, ${step.normY}) / 1000"
                                            } else {
                                                ""
                                            },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanElectric,
                                )
                                Text(
                                    text = "Model: ${sessionState.modelUsed} • ${sessionState.note}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                        if (attachedScreenshot != null) {
                            ScreenshotTargetPreview(bitmap = attachedScreenshot, step = step)
                        }
                    }

                    is AssistantSessionState.BlockedBySafety -> {
                        Surface(
                            color = CoralStopContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, CoralStop),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = CoralStop,
                                )
                                Column {
                                    Text(
                                        text = "Protected Action Blocked",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = sessionState.reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                    )
                                }
                            }
                        }
                    }

                    is AssistantSessionState.Stopped -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = CoralStop,
                            )
                            Text(
                                text = sessionState.reason,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary,
                            )
                        }
                    }

                    is AssistantSessionState.Error -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = CoralStop,
                            )
                            Text(
                                text = sessionState.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = CoralStop,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BusyStateRow(title: String, subtitle: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(
            color = CyanElectric,
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.5.dp,
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = CyanElectric,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun ScreenshotTargetPreview(bitmap: Bitmap, step: PlannedToolStep) {
    val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.4f, 2.2f)
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(max = 320.dp)
                .aspectRatio(aspect)
                .clip(MaterialTheme.shapes.medium)
                .background(SlateCanvas)
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Attached screenshot with planned target highlight",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        if (step.normX != null && step.normY != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = (step.normX.coerceIn(0, 1000) / 1000f) * size.width
                val cy = (step.normY.coerceIn(0, 1000) / 1000f) * size.height
                val highlightColor =
                    if (step.tool == AssistantToolType.HIGHLIGHT_TEACH) AmberTeach else CyanElectric

                drawCircle(
                    color = highlightColor.copy(alpha = 0.24f),
                    radius = 34.dp.toPx(),
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = highlightColor,
                    radius = 22.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 4.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }
        }
    }
}
