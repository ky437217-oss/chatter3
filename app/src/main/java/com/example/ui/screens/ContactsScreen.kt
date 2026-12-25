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
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DirectoryEntry
import com.example.data.PhoneIndexEntry
import com.example.data.PhoneUtils
import com.example.data.SavedContact
import com.example.data.UiState
import com.example.ui.components.AvatarCircle
import com.example.ui.components.ErrorStatePane
import com.example.ui.components.LoadingCenter
import com.example.ui.theme.ChatterThemeExtras

@Composable
fun ContactsScreen(
    currentUserId: String,
    directoryState: UiState<List<DirectoryEntry>>,
    savedContactsState: UiState<List<SavedContact>> = UiState.Success(emptyList()),
    lookupResult: PhoneIndexEntry? = null,
    isLookingUp: Boolean = false,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelectContact: (DirectoryEntry) -> Unit,
    onOpenSelfChat: () -> Unit,
    onCreateGroupClick: () -> Unit,
    onLookupPhone: (String) -> Unit = {},
    onClearLookup: () -> Unit = {},
    onAddContactByNumber: (name: String, phone: String, note: String?, onDone: () -> Unit) -> Unit = { _, _, _, done -> done() },
    onDeleteSavedContact: (String) -> Unit = {},
    onStartCall: (peerId: String, peerName: String, peerPhoto: String?, callType: String) -> Unit = { _, _, _, _ -> },
    onNotify: (String) -> Unit = {}
) {
    val palette = ChatterThemeExtras.palette
    val context = LocalContext.current
    var showAddByNumber by remember { mutableStateOf(false) }
    var pendingDeleteContact by remember { mutableStateOf<SavedContact?>(null) }

    val openDialer: (String) -> Unit = { raw ->
        val telUri = PhoneUtils.toDialUriString(raw)
        if (telUri != null) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(telUri)))
            }.onFailure {
                onNotify("No phone dialer available on this device.")
            }
        } else {
            onNotify("Invalid phone number.")
        }
    }

    val shareInvite: (String, String) -> Unit = { name, phone ->
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Hey $name! Join me on Chatter for fast AI-powered chats & calls. Saved number: $phone"
            )
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Invite $name to Chatter"))
        }.onFailure {
            onNotify("Could not open share menu.")
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text(stringResource(R.string.search_contacts_hint)) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = "Search contacts")
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("search_contacts_input")
        )

        val savedList = (savedContactsState as? UiState.Success)?.data.orEmpty()
        val filteredSaved = remember(savedList, searchQuery) {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) savedList
            else savedList.filter {
                it.name.lowercase().contains(q) ||
                    it.phoneDisplay.lowercase().contains(q) ||
                    it.phoneNormalized.contains(q)
            }
        }

        when (directoryState) {
            is UiState.Loading -> LoadingCenter()
            is UiState.Error -> ErrorStatePane(message = directoryState.message)
            is UiState.Success -> {
                val others = remember(directoryState.data, searchQuery, currentUserId) {
                    val q = searchQuery.trim().lowercase()
                    directoryState.data.filter { entry ->
                        entry.userId != currentUserId &&
                            (q.isEmpty() ||
                                entry.displayName.lowercase().contains(q) ||
                                entry.about.lowercase().contains(q))
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    // Add contact by phone number
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onClearLookup()
                                    showAddByNumber = true
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("contacts_add_by_number_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonAdd,
                                    contentDescription = "Add contact by phone number",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(11.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Add contact by number",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Save a phone number, find them on Chatter, or dial",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Quick Actions
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onCreateGroupClick)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("contacts_new_group_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(
                                name = "New group",
                                isGroup = true,
                                colorIndex = 0,
                                size = 46.dp
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.new_group),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Start a shared room with teammates or friends",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenSelfChat)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("contacts_message_self_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(
                                name = "Saved Messages",
                                isSelf = true,
                                size = 46.dp
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.message_yourself),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.saved_messages_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                    }

                    // Saved contacts by phone number
                    if (filteredSaved.isNotEmpty()) {
                        item {
                            Text(
                                text = "Saved numbers (${filteredSaved.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(filteredSaved, key = { "saved_${it.id}" }) { contact ->
                            val onChatter = !contact.linkedUserId.isNullOrBlank()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (onChatter) {
                                            val peer = directoryState.data.firstOrNull { it.userId == contact.linkedUserId }
                                                ?: DirectoryEntry(
                                                    userId = contact.linkedUserId.orEmpty(),
                                                    displayName = contact.name,
                                                    photoUrl = contact.linkedPhotoUrl
                                                )
                                            onSelectContact(peer)
                                        } else {
                                            openDialer(contact.phoneDisplay)
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarCircle(
                                    name = contact.name,
                                    photoUrl = contact.linkedPhotoUrl,
                                    size = 44.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (onChatter) "${contact.phoneDisplay} • On Chatter" else contact.phoneDisplay,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (onChatter) palette.onlineDot else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (onChatter) {
                                    IconButton(onClick = {
                                        onStartCall(
                                            contact.linkedUserId.orEmpty(),
                                            contact.name,
                                            contact.linkedPhotoUrl,
                                            "voice"
                                        )
                                    }) {
                                        Icon(Icons.Rounded.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = {
                                        onStartCall(
                                            contact.linkedUserId.orEmpty(),
                                            contact.name,
                                            contact.linkedPhotoUrl,
                                            "video"
                                        )
                                    }) {
                                        Icon(Icons.Rounded.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
                                    }
                                } else {
                                    IconButton(onClick = { openDialer(contact.phoneDisplay) }) {
                                        Icon(Icons.Rounded.Dialpad, contentDescription = "Dial number", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { shareInvite(contact.name, contact.phoneDisplay) }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Invite to Chatter", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                IconButton(onClick = { pendingDeleteContact = contact }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete contact", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        item {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        }
                    }

                    item {
                        Text(
                            text = "People on Chatter (${others.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    if (others.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 32.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(R.string.empty_contacts_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.empty_contacts_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        items(others, key = { it.userId }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectContact(entry) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarCircle(
                                    name = entry.displayName,
                                    photoUrl = entry.photoUrl,
                                    size = 46.dp,
                                    showOnlineDot = entry.online
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (entry.online) "Online • ${entry.about}" else entry.about,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (entry.online) palette.onlineDot else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onSelectContact(entry) }) {
                                    Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = "Message", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onStartCall(entry.userId, entry.displayName, entry.photoUrl, "voice") }) {
                                    Icon(Icons.Rounded.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onStartCall(entry.userId, entry.displayName, entry.photoUrl, "video") }) {
                                    Icon(Icons.Rounded.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddByNumber) {
        AddContactByNumberDialog(
            lookupResult = lookupResult,
            isLookingUp = isLookingUp,
            onLookup = onLookupPhone,
            onDismiss = {
                onClearLookup()
                showAddByNumber = false
            },
            onSave = { name, phone, note ->
                onAddContactByNumber(name, phone, note) {
                    showAddByNumber = false
                }
            }
        )
    }

    pendingDeleteContact?.let { contact ->
        AlertDialog(
            onDismissRequest = { pendingDeleteContact = null },
            title = { Text("Remove contact?") },
            text = { Text("Remove ${contact.name} (${contact.phoneDisplay}) from your saved numbers?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSavedContact(contact.id)
                        pendingDeleteContact = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteContact = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AddContactByNumberDialog(
    lookupResult: PhoneIndexEntry?,
    isLookingUp: Boolean,
    onLookup: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, note: String?) -> Unit
) {
    var nameDraft by remember { mutableStateOf("") }
    var phoneDraft by remember { mutableStateOf("") }
    var noteDraft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add contact by number") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = phoneDraft,
                    onValueChange = { if (it.length <= 20) phoneDraft = it },
                    label = { Text("Phone number (with country code)") },
                    placeholder = { Text("+91 98765 43210") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_contact_phone_input")
                )
                OutlinedButton(
                    onClick = { onLookup(phoneDraft) },
                    enabled = !isLookingUp && PhoneUtils.normalizePhoneDigits(phoneDraft) != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isLookingUp) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Check if on Chatter")
                }

                if (lookupResult != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(name = lookupResult.displayName, photoUrl = lookupResult.photoUrl, size = 36.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${lookupResult.displayName} is on Chatter!",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = lookupResult.about,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = {
                                if (nameDraft.isBlank()) nameDraft = lookupResult.displayName
                            }) {
                                Text("Use")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { if (it.length <= 80) nameDraft = it },
                    label = { Text("Contact name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_contact_name_input")
                )
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { if (it.length <= 160) noteDraft = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resolvedName = nameDraft.ifBlank { lookupResult?.displayName.orEmpty() }
                    onSave(resolvedName, phoneDraft, noteDraft.ifBlank { null })
                },
                enabled = (nameDraft.isNotBlank() || lookupResult != null) &&
                    PhoneUtils.normalizePhoneDigits(phoneDraft) != null,
                modifier = Modifier.testTag("save_contact_button")
            ) {
                Text("Save contact")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
