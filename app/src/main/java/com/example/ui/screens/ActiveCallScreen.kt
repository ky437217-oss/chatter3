package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.data.CallRoom
import com.example.data.ChatterContactsCallsRepo
import com.example.data.WebRtcCallManager
import com.example.ui.components.AvatarCircle
import com.example.ui.components.formatDuration
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun ActiveCallScreen(
    room: CallRoom?,
    currentUserId: String,
    repo: ChatterContactsCallsRepo,
    onAccept: (CallRoom) -> Unit,
    onDecline: (CallRoom) -> Unit,
    onUpdateMedia: (room: CallRoom, muted: Boolean, videoOn: Boolean) -> Unit,
    onEndCall: (room: CallRoom?, durationSec: Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val isVideoCall = room?.callType == "video"
    var isMuted by remember(room?.id) { mutableStateOf(false) }
    var isSpeakerOn by remember(room?.id, isVideoCall) { mutableStateOf(isVideoCall) }
    var isVideoEnabled by remember(room?.id, isVideoCall) { mutableStateOf(isVideoCall) }
    var useFrontCamera by remember(room?.id) { mutableStateOf(true) }
    var elapsedSeconds by remember(room?.id) { mutableLongStateOf(0L) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(room?.id, isVideoCall) {
        val missing = buildList {
            if (!hasMicPermission) add(Manifest.permission.RECORD_AUDIO)
            if (isVideoCall && !hasCameraPermission) add(Manifest.permission.CAMERA)
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    // Real peer-to-peer WebRTC manager tied to the active call room
    val rtcManager = remember(room?.id, room?.callerId, isVideoCall) {
        if (room != null && room.id.isNotBlank()) {
            WebRtcCallManager(
                context = context.applicationContext,
                roomId = room.id,
                currentUserId = currentUserId,
                isCaller = room.callerId == currentUserId,
                isVideoCall = isVideoCall,
                repo = repo,
                scope = scope
            )
        } else null
    }

    val mediaStatus by (rtcManager?.mediaStatus?.collectAsState()
        ?: remember { mutableStateOf("Connecting…") })
    val localVideoTrack by (rtcManager?.localVideoTrack?.collectAsState()
        ?: remember { mutableStateOf<VideoTrack?>(null) })
    val remoteVideoTrack by (rtcManager?.remoteVideoTrack?.collectAsState()
        ?: remember { mutableStateOf<VideoTrack?>(null) })

    val shouldStartRtc = room != null && (
        (room.callerId == currentUserId && room.status in setOf("ringing", "active")) ||
            (room.calleeId == currentUserId && room.status == "active")
        )

    LaunchedEffect(rtcManager, shouldStartRtc, hasMicPermission, hasCameraPermission) {
        if (rtcManager != null && shouldStartRtc && (hasMicPermission || (isVideoCall && hasCameraPermission))) {
            rtcManager.start(
                hasMicPermission = hasMicPermission,
                hasCameraPermission = hasCameraPermission
            )
        }
    }

    LaunchedEffect(rtcManager, isMuted) {
        rtcManager?.setMuted(isMuted)
    }

    LaunchedEffect(rtcManager, isVideoEnabled) {
        rtcManager?.setVideoEnabled(isVideoEnabled)
    }

    DisposableEffect(rtcManager) {
        onDispose {
            rtcManager?.close()
        }
    }

    // Manage real Android communication audio routing while in call
    DisposableEffect(audioManager, isSpeakerOn, isMuted) {
        if (audioManager != null) {
            runCatching {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.isMicrophoneMute = isMuted
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val targetType = if (isSpeakerOn) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    val device = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == targetType }
                    if (device != null) {
                        audioManager.setCommunicationDevice(device)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = isSpeakerOn
                }
            }
        }
        onDispose {
            if (audioManager != null) {
                runCatching {
                    audioManager.isMicrophoneMute = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        audioManager.clearCommunicationDevice()
                    } else {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = false
                    }
                    audioManager.mode = AudioManager.MODE_NORMAL
                }
            }
        }
    }

    // Live timer when active
    LaunchedEffect(room?.status) {
        if (room?.status == "active") {
            while (true) {
                delay(1_000L)
                elapsedSeconds += 1L
            }
        }
    }

    // Automatically close when remote ends or declines
    LaunchedEffect(room?.status) {
        if (room != null && room.status in setOf("ended", "declined", "missed")) {
            delay(900L)
            onEndCall(room, elapsedSeconds)
        }
    }

    BackHandler {
        onEndCall(room, elapsedSeconds)
    }

    // Keep screen awake during active/ringing calls
    val view = LocalView.current
    DisposableEffect(view) {
        val prev = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = prev }
    }

    val pulseTransition = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    val peerName = room?.peerNameFor(currentUserId) ?: "Chatter Call"
    val peerPhoto = room?.peerPhotoFor(currentUserId)
    val isIncomingRinging = room != null && room.status == "ringing" && room.calleeId == currentUserId
    val isEndedOrDeclined = room?.status in setOf("ended", "declined")
    val showRemoteFullScreen = isVideoCall && remoteVideoTrack != null && !isEndedOrDeclined
    val showLocalFullScreen = isVideoCall && !showRemoteFullScreen && localVideoTrack != null && isVideoEnabled && hasCameraPermission && !isEndedOrDeclined
    val showLocalPip = isVideoCall && showRemoteFullScreen && localVideoTrack != null && isVideoEnabled && hasCameraPermission

    val statusLabel = when (room?.status) {
        "ringing" -> if (isIncomingRinging) "Incoming ${room.callType} call..." else "Ringing..."
        "active" -> formatDuration(elapsedSeconds)
        "declined" -> "Call declined"
        "ended" -> "Call ended"
        "missed" -> "No answer"
        else -> "Connecting..."
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E1022), Color(0xFF1A1E3E), Color(0xFF0C0E1B))
                )
            )
    ) {
        // Full-screen remote video track (or local preview until remote arrives)
        if (rtcManager != null && showRemoteFullScreen) {
            WebRtcVideoView(
                videoTrack = remoteVideoTrack,
                eglBase = rtcManager.eglBase,
                mirror = false,
                modifier = Modifier.fillMaxSize()
            )
        } else if (rtcManager != null && showLocalFullScreen) {
            WebRtcVideoView(
                videoTrack = localVideoTrack,
                eglBase = rtcManager.eglBase,
                mirror = useFrontCamera,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (showRemoteFullScreen || showLocalFullScreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Black.copy(alpha = 0.12f),
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        }

        // Local picture-in-picture overlay during active two-way video call
        if (rtcManager != null && showLocalPip) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.5f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 64.dp, end = 16.dp)
                    .size(width = 104.dp, height = 148.dp)
            ) {
                WebRtcVideoView(
                    videoTrack = localVideoTrack,
                    eglBase = rtcManager.eglBase,
                    mirror = useFrontCamera,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top peer info
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                ) {
                    Text(
                        text = if (isVideoCall) "Video Call • WebRTC" else "Voice Call • WebRTC",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                if (!showRemoteFullScreen && !showLocalFullScreen) {
                    val isWaiting = room?.status == "ringing" ||
                        mediaStatus.contains("Calling", ignoreCase = true) ||
                        mediaStatus.contains("Connecting", ignoreCase = true)
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(144.dp)) {
                        if (isWaiting) {
                            Box(
                                modifier = Modifier
                                    .size(116.dp)
                                    .scale(pulseScale)
                                    .alpha(pulseAlpha)
                                    .border(2.dp, Color(0xFF9DE6FF), CircleShape)
                            )
                        }
                        AvatarCircle(
                            name = peerName,
                            photoUrl = peerPhoto,
                            size = 112.dp
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                Text(
                    text = peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF9DE6FF)
                )

                if (room != null && room.isPeerMutedFor(currentUserId) && room.status == "active") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "$peerName is muted",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }

                if ((!hasMicPermission || (isVideoCall && !hasCameraPermission)) && room?.status !in setOf("ended", "declined")) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (isVideoCall) {
                                    "Microphone and camera permissions are needed for video calls."
                                } else {
                                    "Microphone permission is needed to send your voice."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    val req = if (isVideoCall) {
                                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        arrayOf(Manifest.permission.RECORD_AUDIO)
                                    }
                                    permissionLauncher.launch(req)
                                }
                            ) {
                                Text(if (isVideoCall) "Allow camera & mic" else "Allow microphone")
                            }
                        }
                    }
                }
            }

            // Bottom controls
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = mediaStatus,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (mediaStatus.contains("failed", ignoreCase = true) ||
                        mediaStatus.contains("error", ignoreCase = true)
                    ) Color(0xFFFFB4AB)
                    else Color.White.copy(alpha = 0.82f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                )

                if (isIncomingRinging) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { onDecline(room) },
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE53935))
                                    .testTag("decline_call_button")
                            ) {
                                Icon(Icons.Rounded.CallEnd, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Decline", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { onAccept(room) },
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00C896))
                                    .testTag("accept_call_button")
                            ) {
                                Icon(
                                    if (isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                    contentDescription = "Accept",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Accept", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(36.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CallControlButton(
                                icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                label = if (isMuted) "Muted" else "Mic",
                                active = !isMuted,
                                onClick = {
                                    isMuted = !isMuted
                                    if (room != null) onUpdateMedia(room, isMuted, isVideoEnabled)
                                }
                            )
                            CallControlButton(
                                icon = if (isVideoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                label = if (isVideoEnabled) "Video" else "Off",
                                active = isVideoEnabled,
                                onClick = {
                                    if (!hasCameraPermission) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                    } else {
                                        isVideoEnabled = !isVideoEnabled
                                        if (room != null) onUpdateMedia(room, isMuted, isVideoEnabled)
                                    }
                                }
                            )
                            CallControlButton(
                                icon = if (isSpeakerOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                label = if (isSpeakerOn) "Speaker" else "Earpiece",
                                active = isSpeakerOn,
                                onClick = { isSpeakerOn = !isSpeakerOn }
                            )
                            if (isVideoEnabled && hasCameraPermission && localVideoTrack != null) {
                                CallControlButton(
                                    icon = Icons.Rounded.Cameraswitch,
                                    label = "Flip",
                                    active = false,
                                    onClick = {
                                        useFrontCamera = !useFrontCamera
                                        rtcManager?.switchCamera()
                                    }
                                )
                            }
                            IconButton(
                                onClick = { onEndCall(room, elapsedSeconds) },
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE53935))
                                    .testTag("end_call_button")
                            ) {
                                Icon(
                                    Icons.Rounded.CallEnd,
                                    contentDescription = "End call",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(
                    if (active) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.35f)
                )
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(23.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun WebRtcVideoView(
    videoTrack: VideoTrack?,
    eglBase: EglBase,
    mirror: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember(eglBase) {
        SurfaceViewRenderer(context).apply {
            init(eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setMirror(mirror)
        }
    }

    LaunchedEffect(renderer, mirror) {
        renderer.setMirror(mirror)
    }

    DisposableEffect(renderer, videoTrack) {
        videoTrack?.addSink(renderer)
        onDispose {
            runCatching { videoTrack?.removeSink(renderer) }
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.release() }
        }
    }

    AndroidView(
        factory = { renderer },
        modifier = modifier
    )
}

@Composable
fun IncomingCallBanner(
    room: CallRoom,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF1A1E3E),
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, Color(0xFF6C63FF).copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("incoming_call_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarCircle(name = room.callerName, photoUrl = room.callerPhotoUrl, size = 46.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = room.callerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Incoming ${room.callType} call...",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9DE6FF)
                )
            }
            IconButton(
                onClick = onDecline,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE53935))
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = "Decline call", tint = Color.White)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C896)),
                shape = CircleShape,
                modifier = Modifier.height(48.dp)
            ) {
                Icon(
                    if (room.callType == "video") Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = "Accept call",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Answer", color = Color.White)
            }
        }
    }
}
