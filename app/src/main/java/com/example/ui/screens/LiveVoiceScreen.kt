package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.voice.LiveTranscriptTurn
import com.example.voice.LiveVoiceController
import com.example.voice.LiveVoiceStatus
import com.example.voice.LiveVoiceUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveVoiceScreen(
    state: LiveVoiceUiState,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onStartLive: () -> Unit,
    onStopLive: () -> Unit,
    onSendTextNudge: (String) -> Unit,
    onClearTranscript: () -> Unit,
    onSaveTranscriptToChat: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showMicRationale by remember { mutableStateOf(false) }
    var textNudge by remember { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartLive()
        } else {
            showMicRationale = true
        }
    }

    fun handleToggleLive() {
        when (state.status) {
            LiveVoiceStatus.ACTIVE, LiveVoiceStatus.CONNECTING -> onStopLive()
            LiveVoiceStatus.IDLE, LiveVoiceStatus.ERROR -> {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    onStartLive()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    LaunchedEffect(state.turns.size, state.turns.lastOrNull()?.text?.length) {
        if (state.turns.isNotEmpty()) {
            listState.animateScrollToItem(state.turns.lastIndex)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (showDrawerButton) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                        }
                    }
                },
                title = {
                    Column {
                        Text("Live Voice Studio", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Gemini 3.8 Live • Real-Time Audio",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    if (state.turns.isNotEmpty() && state.status != LiveVoiceStatus.ACTIVE) {
                        IconButton(onClick = onClearTranscript) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "Clear transcript"
                            )
                        }
                    }
                }
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Voice Orb & Status Header
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LiveVoiceOrb(status = state.status, onClick = ::handleToggleLive)

                Text(
                    text = when (state.status) {
                        LiveVoiceStatus.IDLE -> "Tap the orb to start a live voice conversation"
                        LiveVoiceStatus.CONNECTING -> "Connecting to Gemini 3.8 Live…"
                        LiveVoiceStatus.ACTIVE -> "Live • ${formatDuration(state.elapsedSeconds)} (Interruptions enabled)"
                        LiveVoiceStatus.ERROR -> state.errorMessage ?: "Connection interrupted"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = when (state.status) {
                        LiveVoiceStatus.ACTIVE -> MaterialTheme.colorScheme.secondary
                        LiveVoiceStatus.ERROR -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center
                )

                // Voice Picker Chips (selectable when idle)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    items(LiveVoiceController.AVAILABLE_VOICES) { voice ->
                        FilterChip(
                            selected = state.voiceName == voice,
                            enabled = state.status != LiveVoiceStatus.ACTIVE &&
                                state.status != LiveVoiceStatus.CONNECTING,
                            onClick = { onSelectVoice(voice) },
                            label = { Text(voice) },
                            leadingIcon = if (state.voiceName == voice) {
                                {
                                    Icon(
                                        Icons.Outlined.RecordVoiceOver,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            // Live Bidirectional Transcript
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
            ) {
                if (state.turns.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Full-Duplex Voice Conversation",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Speak naturally with Gemini 3.8 Live. You can interrupt mid-sentence anytime, switch speaker voices above, and save the full live transcript into your local Room chat history.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                items(state.turns, key = { it.id }) { turn ->
                    LiveTranscriptRow(turn = turn)
                }
            }

            // Bottom Controls
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.status == LiveVoiceStatus.ACTIVE) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = textNudge,
                                onValueChange = { textNudge = it },
                                placeholder = { Text("Send silent text context to session…") },
                                singleLine = true,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    if (textNudge.isNotBlank()) {
                                        onSendTextNudge(textNudge)
                                        textNudge = ""
                                    }
                                },
                                enabled = textNudge.isNotBlank(),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send text to live session"
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = ::handleToggleLive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.status == LiveVoiceStatus.ACTIVE ||
                                    state.status == LiveVoiceStatus.CONNECTING
                                ) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("live_voice_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (state.status == LiveVoiceStatus.ACTIVE ||
                                    state.status == LiveVoiceStatus.CONNECTING
                                ) {
                                    Icons.Filled.CallEnd
                                } else {
                                    Icons.Filled.Mic
                                },
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when (state.status) {
                                    LiveVoiceStatus.IDLE, LiveVoiceStatus.ERROR -> "Start Voice Conversation"
                                    LiveVoiceStatus.CONNECTING -> "Cancel Connection"
                                    LiveVoiceStatus.ACTIVE -> "End Live Session"
                                }
                            )
                        }

                        if (state.turns.isNotEmpty() && state.status != LiveVoiceStatus.ACTIVE) {
                            OutlinedButton(
                                onClick = onSaveTranscriptToChat,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("save_live_transcript_button")
                            ) {
                                Icon(
                                    Icons.Outlined.SaveAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Chat")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            title = { Text("Microphone Permission") },
            text = {
                Text("Microphone access is required for real-time voice conversations with Gemini 3.8 Live.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showMicRationale = false
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) {
                    Text("Not now")
                }
            }
        )
    }
}

@Composable
private fun LiveVoiceOrb(
    status: LiveVoiceStatus,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_orb_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (status == LiveVoiceStatus.ACTIVE) 1.14f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val outerColor = when (status) {
        LiveVoiceStatus.ACTIVE -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
        LiveVoiceStatus.CONNECTING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        LiveVoiceStatus.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
        LiveVoiceStatus.IDLE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(128.dp)
            .scale(if (status == LiveVoiceStatus.ACTIVE || status == LiveVoiceStatus.CONNECTING) pulseScale else 1f)
            .clip(CircleShape)
            .background(outerColor)
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = when (status) {
                            LiveVoiceStatus.ACTIVE -> listOf(
                                MaterialTheme.colorScheme.secondary,
                                MaterialTheme.colorScheme.primary
                            )
                            LiveVoiceStatus.ERROR -> listOf(
                                MaterialTheme.colorScheme.error,
                                MaterialTheme.colorScheme.errorContainer
                            )
                            else -> listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        }
                    )
                )
        ) {
            if (status == LiveVoiceStatus.CONNECTING) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(34.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = "Live voice orb",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveTranscriptRow(turn: LiveTranscriptTurn) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (turn.isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (turn.isUser) 18.dp else 4.dp,
                bottomEnd = if (turn.isUser) 4.dp else 18.dp
            ),
            color = if (turn.isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            modifier = Modifier.widthIn(max = 360.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = if (turn.isUser) "You" else "Gemini 3.8 Live",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (turn.isUser) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = turn.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (turn.isUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
        }
    }
}

private fun formatDuration(totalSeconds: Int): String {
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "%02d:%02d".format(m, s)
}
