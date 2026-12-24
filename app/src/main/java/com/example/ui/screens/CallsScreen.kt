package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CallLog
import com.example.data.DirectoryEntry
import com.example.data.PhoneUtils
import com.example.data.SavedContact
import com.example.data.UiState
import com.example.ui.components.AvatarCircle
import com.example.ui.components.ErrorStatePane
import com.example.ui.components.LoadingCenter
import com.example.ui.components.formatDuration
import com.example.ui.components.formatRelativeTimestamp

@Composable
fun CallsScreen(
    currentUserId: String,
    callsState: UiState<List<CallLog>>,
    directory: List<DirectoryEntry>,
    savedContacts: List<SavedContact> = emptyList(),
    onStartCall: (peerId: String, peerName: String, photoUrl: String?, callType: String) -> Unit = { _, _, _, _ -> },
    onLogCall: (peerId: String, peerName: String, photoUrl: String?, callType: String, direction: String, durationSec: Long) -> Unit,
    onDeleteCall: (String) -> Unit,
    onOpenCallConversation: (String) -> Unit,
    onNotify: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var showLogDialog by remember { mutableStateOf(false) }
    var showDialDialog by remember { mutableStateOf(false) }

    when (callsState) {
        is UiState.Loading -> LoadingCenter()
        is UiState.Error -> ErrorStatePane(message = callsState.message)
        is UiState.Success -> {
            val calls = callsState.data
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recent",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { showDialDialog = true },
                                modifier = Modifier.testTag("new_call_dial_button")
                            ) {
                                Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Call / Dial")
                            }
                            TextButton(
                                onClick = { showLogDialog = true },
                                modifier = Modifier.testTag("log_call_button")
                            ) {
                                Icon(Icons.Rounded.AddIcCall, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Log")
                            }
                        }
                    }
                }

                if (calls.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 56.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = stringResource(R.string.empty_calls_title),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Start an in-app voice or video call with anyone on Chatter, or dial any phone number.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = { showDialDialog = true },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start a call")
                            }
                        }
                    }
                } else {
                    items(calls, key = { it.id }) { log ->
                        CallLogRow(
                            log = log,
                            onClick = {
                                log.conversationId?.takeIf { it.isNotBlank() }?.let(onOpenCallConversation)
                            },
                            onVoiceCall = {
                                onStartCall(log.peerId, log.peerName, log.peerPhotoUrl, "voice")
                            },
                            onVideoCall = {
                                onStartCall(log.peerId, log.peerName, log.peerPhotoUrl, "video")
                            },
                            onDelete = { onDeleteCall(log.id) }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }

    if (showDialDialog) {
        StartCallOrDialDialog(
            currentUserId = currentUserId,
            directory = directory,
            savedContacts = savedContacts,
            onDismiss = { showDialDialog = false },
            onStartInApp = { peerId, peerName, photo, callType ->
                showDialDialog = false
                onStartCall(peerId, peerName, photo, callType)
            },
            onDialPhone = { raw ->
                val tel = PhoneUtils.toDialUriString(raw)
                if (tel != null) {
                    showDialDialog = false
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(tel)))
                    }.onFailure {
                        onNotify("No phone dialer available on this device.")
                    }
                } else {
                    onNotify("Enter a valid phone number.")
                }
            }
        )
    }

    if (showLogDialog) {
        LogCallDialog(
            currentUserId = currentUserId,
            directory = directory,
            onDismiss = { showLogDialog = false },
            onSave = { peerId, peerName, photoUrl, callType, direction, durationSec ->
                onLogCall(peerId, peerName, photoUrl, callType, direction, durationSec)
                showLogDialog = false
            }
        )
    }
}

@Composable
private fun CallLogRow(
    log: CallLog,
    onClick: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    onDelete: () -> Unit
) {
    val directionIcon = when (log.direction) {
        "incoming" -> Icons.AutoMirrored.Rounded.CallReceived
        "missed" -> Icons.AutoMirrored.Rounded.CallMissed
        else -> Icons.AutoMirrored.Rounded.CallMade
    }
    val directionColor = if (log.direction == "missed") {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !log.conversationId.isNullOrBlank(), onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarCircle(name = log.peerName, photoUrl = log.peerPhotoUrl, size = 48.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.peerName,
                style = MaterialTheme.typography.titleMedium,
                color = if (log.direction == "missed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = directionIcon,
                    contentDescription = log.direction,
                    tint = directionColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                val durationSuffix = if (log.durationSec > 0L) " • ${formatDuration(log.durationSec)}" else ""
                Text(
                    text = "${formatRelativeTimestamp(log.createdAt)}$durationSuffix",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onVoiceCall) {
            Icon(Icons.Rounded.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onVideoCall) {
            Icon(Icons.Rounded.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete call log", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StartCallOrDialDialog(
    currentUserId: String,
    directory: List<DirectoryEntry>,
    savedContacts: List<SavedContact>,
    onDismiss: () -> Unit,
    onStartInApp: (peerId: String, peerName: String, photoUrl: String?, callType: String) -> Unit,
    onDialPhone: (String) -> Unit
) {
    val peers = remember(directory, currentUserId) {
        directory.filter { it.userId != currentUserId }
    }
    var phoneDraft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start call or dial") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = phoneDraft,
                    onValueChange = { if (it.length <= 20) phoneDraft = it },
                    label = { Text("Dial phone number") },
                    placeholder = { Text("+91 98765 43210") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onDialPhone(phoneDraft) },
                    enabled = PhoneUtils.normalizePhoneDigits(phoneDraft) != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Call via Phone Dialer")
                }

                if (peers.isNotEmpty() || savedContacts.any { !it.linkedUserId.isNullOrBlank() }) {
                    HorizontalDivider()
                    Text("In-app Voice / Video", style = MaterialTheme.typography.labelMedium)
                    peers.take(5).forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(name = entry.displayName, photoUrl = entry.photoUrl, size = 34.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = entry.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { onStartInApp(entry.userId, entry.displayName, entry.photoUrl, "voice") }) {
                                Icon(Icons.Rounded.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onStartInApp(entry.userId, entry.displayName, entry.photoUrl, "video") }) {
                                Icon(Icons.Rounded.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun LogCallDialog(
    currentUserId: String,
    directory: List<DirectoryEntry>,
    onDismiss: () -> Unit,
    onSave: (peerId: String, peerName: String, photoUrl: String?, callType: String, direction: String, durationSec: Long) -> Unit
) {
    val peers = remember(directory, currentUserId) {
        directory.filter { it.userId != currentUserId }
    }
    var contactName by remember { mutableStateOf(peers.firstOrNull()?.displayName ?: "") }
    var callType by remember { mutableStateOf("voice") }
    var direction by remember { mutableStateOf("outgoing") }
    var durationText by remember { mutableStateOf("45") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log call") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { if (it.length <= 80) contactName = it },
                    label = { Text("Contact name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = callType == "voice",
                        onClick = { callType = "voice" },
                        label = { Text("Voice") }
                    )
                    FilterChip(
                        selected = callType == "video",
                        onClick = { callType = "video" },
                        label = { Text("Video") }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = direction == "outgoing",
                        onClick = { direction = "outgoing" },
                        label = { Text("Outgoing") }
                    )
                    FilterChip(
                        selected = direction == "incoming",
                        onClick = { direction = "incoming" },
                        label = { Text("Incoming") }
                    )
                    FilterChip(
                        selected = direction == "missed",
                        onClick = { direction = "missed" },
                        label = { Text("Missed") }
                    )
                }
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { if (it.length <= 5) durationText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Duration (seconds)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val matched = peers.firstOrNull { it.displayName.equals(contactName.trim(), true) }
                    onSave(
                        matched?.userId ?: "manual_${contactName.trim().lowercase().replace(Regex("[^a-z0-9]"), "_")}",
                        contactName.trim(),
                        matched?.photoUrl,
                        callType,
                        direction,
                        durationText.toLongOrNull()?.coerceIn(0L, 86400L) ?: 0L
                    )
                },
                enabled = contactName.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
