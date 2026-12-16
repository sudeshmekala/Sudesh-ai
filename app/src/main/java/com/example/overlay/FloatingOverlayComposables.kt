package com.example.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AssistantSessionState
import com.example.model.PlannedToolStep
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTeach
import com.example.ui.theme.CoralStop
import com.example.ui.theme.CoralStopContainer
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.SlateCanvas
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceBorder
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoiceListeningState

@Composable
fun FloatingOverlayBubble(
    isBusy: Boolean,
    hasTeachHighlight: Boolean,
    onTap: () -> Unit,
    onDragDelta: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ringColor =
        when {
            isBusy -> CoralStop
            hasTeachHighlight -> AmberTeach
            else -> CyanElectric
        }
    Surface(
        shape = CircleShape,
        color = SlateCanvas.copy(alpha = 0.94f),
        border = BorderStroke(2.dp, ringColor),
        shadowElevation = 10.dp,
        modifier =
            modifier
                .size(60.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onTap() })
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount.x, dragAmount.y)
                    }
                }
                .testTag("floating_overlay_bubble"),
    ) {
        Box(
            modifier =
                Modifier.clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(ringColor.copy(alpha = 0.25f), SlateCanvas)
                        )
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    color = CoralStop,
                    modifier = Modifier.size(30.dp),
                    strokeWidth = 2.5.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.TouchApp,
                    contentDescription = "Open TabPilot floating panel",
                    tint = ringColor,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
fun FloatingControlPanel(
    commandText: String,
    sessionState: AssistantSessionState,
    voiceState: VoiceListeningState,
    preferTeachMode: Boolean,
    activeTeachHighlight: PlannedToolStep?,
    voiceStatusNotice: String? = null,
    canControlScreen: Boolean = true,
    onOpenAccessibilitySettings: () -> Unit = {},
    onCommandTextChanged: (String) -> Unit,
    onToggleTeachMode: (Boolean) -> Unit,
    onVoiceClick: () -> Unit,
    onSubmitClick: () -> Unit,
    onStopClick: () -> Unit,
    onApproveConfirmation: () -> Unit,
    onSkipConfirmation: () -> Unit,
    onClearHighlight: () -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isListening = voiceState is VoiceListeningState.Listening

    Surface(
        shape = MaterialTheme.shapes.large,
        color = SlateSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.5.dp, SlateSurfaceBorder),
        shadowElevation = 14.dp,
        modifier = modifier.widthIn(min = 320.dp, max = 380.dp).testTag("floating_overlay_panel"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                        imageVector = Icons.Filled.TouchApp,
                        contentDescription = null,
                        tint = CyanElectric,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }

                Button(
                    onClick = onStopClick,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = CoralStop,
                            contentColor = TextPrimary,
                        ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .testTag("overlay_stop_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.StopCircle,
                        contentDescription = stringResource(R.string.stop_button_cd),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.stop_button_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                IconButton(
                    onClick = onMinimize,
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .testTag("overlay_minimize_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloseFullscreen,
                        contentDescription = "Minimize floating panel",
                        tint = TextSecondary,
                    )
                }
            }

            if (!canControlScreen) {
                Surface(
                    color = AmberContainer,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, AmberTeach.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().testTag("overlay_accessibility_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Accessibility is OFF — only Teach/Preview runs.",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberTeach,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = onOpenAccessibilitySettings,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, AmberTeach),
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text(
                                text = "Enable",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberTeach,
                            )
                        }
                    }
                }
            }

            when (sessionState) {
                is AssistantSessionState.AwaitingConfirmation -> {
                    Surface(
                        color = AmberContainer,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, AmberTeach),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = AmberTeach,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Confirm ${sessionState.category.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AmberTeach,
                                )
                            }
                            Text(
                                text = sessionState.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onApproveConfirmation,
                                    colors =
                                        ButtonDefaults.buttonColors(
                                            containerColor = EmeraldSafe,
                                            contentColor = SlateCanvas,
                                        ),
                                    modifier =
                                        Modifier.minimumInteractiveComponentSize()
                                            .testTag("overlay_confirm_allow_button"),
                                ) {
                                    Text("Allow")
                                }
                                OutlinedButton(
                                    onClick = onSkipConfirmation,
                                    modifier =
                                        Modifier.minimumInteractiveComponentSize()
                                            .testTag("overlay_confirm_skip_button"),
                                ) {
                                    Text("Skip")
                                }
                            }
                        }
                    }
                }

                is AssistantSessionState.Observing,
                is AssistantSessionState.Planning,
                is AssistantSessionState.Executing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = CyanElectric,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text =
                                when (sessionState) {
                                    is AssistantSessionState.Observing ->
                                        "Capturing screen (Step ${sessionState.stepNumber})…"
                                    is AssistantSessionState.Planning ->
                                        "Thinking (Step ${sessionState.stepNumber})…"
                                    is AssistantSessionState.Executing ->
                                        "Running: ${sessionState.step.targetLabel}"
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CyanElectric,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                is AssistantSessionState.StepPlanned -> {
                    Text(
                        text = sessionState.step.teachHint ?: sessionState.step.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                is AssistantSessionState.BlockedBySafety -> {
                    Text(
                        text = sessionState.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CoralStop,
                    )
                }

                is AssistantSessionState.Stopped -> {
                    Text(
                        text = sessionState.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }

                is AssistantSessionState.Error -> {
                    Text(
                        text = sessionState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CoralStop,
                    )
                }

                AssistantSessionState.Idle -> {}
            }

            if (activeTeachHighlight != null) {
                OutlinedButton(
                    onClick = onClearHighlight,
                    shape = RoundedCornerShape(10.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("overlay_clear_highlight_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.School,
                        contentDescription = null,
                        tint = AmberTeach,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.clear_highlight_button))
                }
            }

            when (voiceState) {
                is VoiceListeningState.Listening -> {
                    Text(
                        text =
                            if (voiceState.partialTranscript.isBlank()) "Listening… say a command or \"Stop\""
                            else "Heard: \"${voiceState.partialTranscript}\"",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanElectric,
                    )
                }

                is VoiceListeningState.Error -> {
                    Text(
                        text = voiceState.message,
                        style = MaterialTheme.typography.labelMedium,
                        color = CoralStop,
                    )
                }

                VoiceListeningState.Idle -> {
                    if (!voiceStatusNotice.isNullOrBlank()) {
                        Text(
                            text = voiceStatusNotice,
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberTeach,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = commandText,
                onValueChange = onCommandTextChanged,
                placeholder = {
                    Text(
                        text = "Type or speak over any app…",
                        color = TextSecondary,
                    )
                },
                singleLine = true,
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanElectric,
                        unfocusedBorderColor = SlateSurfaceBorder,
                        focusedContainerColor = SlateSurfaceElevated,
                        unfocusedContainerColor = SlateSurfaceElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                modifier = Modifier.fillMaxWidth().testTag("overlay_command_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.School,
                        contentDescription = null,
                        tint = if (preferTeachMode) AmberTeach else TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (preferTeachMode) "Teach Only" else "Teach",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (preferTeachMode) AmberTeach else TextPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = preferTeachMode,
                        onCheckedChange = onToggleTeachMode,
                        modifier = Modifier.testTag("overlay_teach_switch"),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onVoiceClick,
                        colors =
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor =
                                    if (isListening) CoralStopContainer else CyanContainer,
                                contentColor = if (isListening) CoralStop else CyanElectric,
                            ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier =
                            Modifier.minimumInteractiveComponentSize()
                                .testTag("overlay_mic_button"),
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = stringResource(R.string.voice_mic_cd),
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Button(
                        onClick = onSubmitClick,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = CyanElectric,
                                contentColor = SlateCanvas,
                            ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier =
                            Modifier.minimumInteractiveComponentSize()
                                .testTag("overlay_run_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Run command from overlay",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
