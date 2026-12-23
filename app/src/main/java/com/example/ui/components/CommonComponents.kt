package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.ChatterThemeExtras
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun AvatarCircle(
    name: String,
    modifier: Modifier = Modifier,
    photoUrl: String? = null,
    colorIndex: Int = abs(name.hashCode()) % AvatarPalette.size,
    size: Dp = 48.dp,
    isGroup: Boolean = false,
    isSelf: Boolean = false,
    showOnlineDot: Boolean = false,
    ringColor: Color? = null
) {
    val safeColor = AvatarPalette[abs(colorIndex) % AvatarPalette.size]
    val secondaryColor = AvatarPalette[(abs(colorIndex) + 2) % AvatarPalette.size]
    val palette = ChatterThemeExtras.palette
    val avatarShape = RoundedCornerShape(size * 0.34f)
    val outerModifier = if (ringColor != null) {
        modifier
            .size(size + 6.dp)
            .border(width = 2.5.dp, color = ringColor, shape = RoundedCornerShape((size + 6.dp) * 0.34f))
            .padding(3.dp)
    } else {
        modifier.size(size)
    }

    Box(modifier = outerModifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(avatarShape)
                .background(
                    Brush.linearGradient(
                        colors = if (isSelf) {
                            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
                        } else {
                            listOf(safeColor, secondaryColor.copy(alpha = 0.85f))
                        }
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                isSelf -> Icon(
                    imageVector = Icons.Rounded.Bookmark,
                    contentDescription = "Saved messages",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.48f)
                )
                isGroup && photoUrl.isNullOrBlank() -> Icon(
                    imageVector = Icons.Rounded.Group,
                    contentDescription = "$name group icon",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.50f)
                )
                !photoUrl.isNullOrBlank() -> AsyncImage(
                    model = photoUrl,
                    contentDescription = "$name avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                else -> {
                    val initials = name.trim()
                        .split(Regex("\\s+"))
                        .filter { it.isNotEmpty() }
                        .take(2)
                        .joinToString("") { it.first().uppercase() }
                        .ifBlank { "?" }
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (size.value * 0.36f).sp,
                        maxLines = 1
                    )
                }
            }
        }
        if (showOnlineDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(palette.onlineDot)
            )
        }
    }
}

@Composable
fun MessageStatusTick(
    status: String,
    tintOverride: Color? = null,
    size: Dp = 16.dp
) {
    val palette = ChatterThemeExtras.palette
    val icon = when (status) {
        "sent" -> Icons.Rounded.Done
        else -> Icons.Rounded.DoneAll
    }
    val tint = when {
        status == "read" -> palette.readTick
        tintOverride != null -> tintOverride
        else -> palette.chatMeta
    }
    val description = when (status) {
        "sent" -> "Sent"
        "delivered" -> "Delivered"
        "read" -> "Read"
        else -> "Sent"
    }
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = tint,
        modifier = Modifier.size(size)
    )
}

@Composable
fun LoadingCenter(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun ErrorStatePane(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.WifiOff,
            contentDescription = "Error",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Couldn't load data",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRetry) {
                Text("Retry")
            }
        }
    }
}

fun formatRelativeTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "now"
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { time = date }
    val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return timeFormat.format(date)

    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = yesterday.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "Yesterday"

    val diffDays = ((now.timeInMillis - target.timeInMillis) / (24L * 60L * 60L * 1000L))
    return if (diffDays in 0..6) {
        SimpleDateFormat("EEE", Locale.getDefault()).format(date)
    } else {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
    }
}

fun formatClockTime(timestamp: Timestamp?): String {
    val date: Date = timestamp?.toDate() ?: Date()
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
}

fun formatDuration(seconds: Long): String {
    val clamped = seconds.coerceAtLeast(0L)
    val mins = clamped / 60L
    val secs = clamped % 60L
    return String.format(Locale.getDefault(), "%d:%02d", mins, secs)
}

fun formatDateSeparator(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "Today"
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { time = date }
    if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    ) return "Today"
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (yesterday.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    ) return "Yesterday"
    return SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(date)
}

fun isSameDay(a: Timestamp?, b: Timestamp?): Boolean {
    if (a == null || b == null) return false
    val c1 = Calendar.getInstance().apply { time = a.toDate() }
    val c2 = Calendar.getInstance().apply { time = b.toDate() }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}
