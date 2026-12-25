package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

private const val RTC_TAG = "WebRtcCallManager"

data class CallSignalPayload(
    val type: String = "",
    val sdp: String = "",
    val senderId: String = ""
)

data class IceCandidatePayload(
    val id: String = "",
    val senderId: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = ""
)

class WebRtcCallManager(
    private val context: Context,
    private val roomId: String,
    private val currentUserId: String,
    private val isCaller: Boolean,
    private val isVideoCall: Boolean,
    private val repo: ChatterContactsCallsRepo,
    private val scope: CoroutineScope
) {
    val eglBase: EglBase = EglBase.create()

    private val _mediaStatus = MutableStateFlow("Setting up call audio…")
    val mediaStatus: StateFlow<String> = _mediaStatus.asStateFlow()

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var offerSent = false
    private var answerSent = false
    private var remoteDescriptionSet = false
    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private val appliedCandidateIds = mutableSetOf<String>()

    private var signalJob: Job? = null
    private var candidateJob: Job? = null
    private var closed = false
    private var started = false

    fun start(hasMicPermission: Boolean, hasCameraPermission: Boolean) {
        if (started || closed) return
        started = true
        try {
            ensureFactoryInitialized(context.applicationContext)
            val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)
            val pcf = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
            factory = pcf

            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
            )
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            }

            val pc = pcf.createPeerConnection(rtcConfig, peerObserver)
                ?: throw IllegalStateException("Could not create WebRTC peer connection.")
            peerConnection = pc

            // Real microphone audio track
            if (hasMicPermission) {
                val audioConstraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                }
                val aSource = pcf.createAudioSource(audioConstraints)
                val aTrack = pcf.createAudioTrack("ARDAMSa0", aSource).apply { setEnabled(true) }
                audioSource = aSource
                localAudioTrack = aTrack
                pc.addTrack(aTrack, listOf("ARDAMS"))
            } else {
                _mediaStatus.value = "Mic permission required for voice"
            }

            // Real camera video track (only for video calls with permission)
            if (isVideoCall && hasCameraPermission) {
                startLocalVideo(pcf, pc)
            }

            _mediaStatus.value = if (isCaller) "Calling…" else "Connecting audio…"
            listenForSignaling()

            if (isCaller) {
                createAndSendOffer()
            }
        } catch (e: Exception) {
            Log.e(RTC_TAG, "WebRTC initialization failed", e)
            _mediaStatus.value = "Audio error: ${e.localizedMessage ?: "failed to start"}"
        }
    }

    private fun startLocalVideo(pcf: PeerConnectionFactory, pc: PeerConnection) {
        val enumerator = Camera2Enumerator(context)
        val deviceName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: enumerator.deviceNames.firstOrNull()
            ?: return
        val capturer = enumerator.createCapturer(deviceName, null) ?: return
        val texHelper = SurfaceTextureHelper.create("ChatterCapThread", eglBase.eglBaseContext)
        val vSource = pcf.createVideoSource(capturer.isScreencast)
        capturer.initialize(texHelper, context, vSource.capturerObserver)
        capturer.startCapture(640, 480, 24)
        val vTrack = pcf.createVideoTrack("ARDAMSv0", vSource).apply { setEnabled(true) }

        videoCapturer = capturer
        surfaceTextureHelper = texHelper
        videoSource = vSource
        _localVideoTrack.value = vTrack
        pc.addTrack(vTrack, listOf("ARDAMS"))
    }

    private fun createAndSendOffer() {
        val pc = peerConnection ?: return
        if (offerSent || closed) return
        offerSent = true
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        pc.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(desc: SessionDescription) {
                if (closed) return
                pc.setLocalDescription(object : SimpleSdpObserver("setLocalOffer") {
                    override fun onSetSuccess() {
                        scope.launch {
                            repo.sendCallSignal(roomId, "offer", desc.description)
                        }
                    }
                }, desc)
            }
        }, constraints)
    }

    private fun handleRemoteOffer(sdp: String) {
        val pc = peerConnection ?: return
        if (answerSent || closed) return
        val offerDesc = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                drainPendingIceCandidates()
                answerSent = true
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
                }
                pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
                    override fun onCreateSuccess(desc: SessionDescription) {
                        if (closed) return
                        pc.setLocalDescription(object : SimpleSdpObserver("setLocalAnswer") {
                            override fun onSetSuccess() {
                                scope.launch {
                                    repo.sendCallSignal(roomId, "answer", desc.description)
                                }
                            }
                        }, desc)
                    }
                }, constraints)
            }
        }, offerDesc)
    }

    private fun handleRemoteAnswer(sdp: String) {
        val pc = peerConnection ?: return
        if (remoteDescriptionSet || closed) return
        val answerDesc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                drainPendingIceCandidates()
            }
        }, answerDesc)
    }

    private fun drainPendingIceCandidates() {
        val pc = peerConnection ?: return
        synchronized(pendingIceCandidates) {
            pendingIceCandidates.forEach { pc.addIceCandidate(it) }
            pendingIceCandidates.clear()
        }
    }

    private fun listenForSignaling() {
        signalJob = scope.launch {
            repo.observeCallSignals(roomId, currentUserId).collect { signal ->
                if (closed || signal.senderId == currentUserId || signal.sdp.isBlank()) return@collect
                when (signal.type) {
                    "offer" -> if (!isCaller) handleRemoteOffer(signal.sdp)
                    "answer" -> if (isCaller) handleRemoteAnswer(signal.sdp)
                }
            }
        }
        candidateJob = scope.launch {
            repo.observeIceCandidates(roomId, currentUserId).collect { list ->
                if (closed) return@collect
                val pc = peerConnection ?: return@collect
                list.forEach { item ->
                    if (item.senderId == currentUserId || item.candidate.isBlank()) return@forEach
                    if (!appliedCandidateIds.add(item.id)) return@forEach
                    val ice = IceCandidate(item.sdpMid, item.sdpMLineIndex, item.candidate)
                    if (remoteDescriptionSet) {
                        pc.addIceCandidate(ice)
                    } else {
                        synchronized(pendingIceCandidates) {
                            pendingIceCandidates.add(ice)
                        }
                    }
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    fun setVideoEnabled(enabled: Boolean) {
        _localVideoTrack.value?.setEnabled(enabled)
    }

    fun switchCamera() {
        runCatching { videoCapturer?.switchCamera(null) }
    }

    fun close() {
        if (closed) return
        closed = true
        signalJob?.cancel()
        candidateJob?.cancel()
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        runCatching { factory?.dispose() }
        factory = null
        _localVideoTrack.value = null
        _remoteVideoTrack.value = null
        runCatching { eglBase.release() }
    }

    private val peerObserver = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
            val statusText = when (state) {
                PeerConnection.IceConnectionState.NEW -> if (isCaller) "Calling…" else "Connecting…"
                PeerConnection.IceConnectionState.CHECKING -> "Connecting audio…"
                PeerConnection.IceConnectionState.CONNECTED,
                PeerConnection.IceConnectionState.COMPLETED ->
                    if (isVideoCall) "Live video & audio connected" else "Live audio connected"
                PeerConnection.IceConnectionState.DISCONNECTED -> "Reconnecting…"
                PeerConnection.IceConnectionState.FAILED -> "Connection failed (strict NAT may need TURN)"
                PeerConnection.IceConnectionState.CLOSED -> "Call ended"
                null -> return
            }
            _mediaStatus.value = statusText
        }
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
        override fun onIceCandidate(candidate: IceCandidate?) {
            if (candidate == null || closed) return
            scope.launch(Dispatchers.IO) {
                repo.addIceCandidate(
                    callRoomId = roomId,
                    sdpMid = candidate.sdpMid ?: "",
                    sdpMLineIndex = candidate.sdpMLineIndex,
                    candidate = candidate.sdp
                )
            }
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
        override fun onAddStream(stream: MediaStream?) {
            stream?.videoTracks?.firstOrNull()?.let { _remoteVideoTrack.value = it }
        }
        override fun onRemoveStream(stream: MediaStream?) = Unit
        override fun onDataChannel(channel: DataChannel?) = Unit
        override fun onRenegotiationNeeded() = Unit
        override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
            val track = receiver?.track()
            if (track is VideoTrack) {
                _remoteVideoTrack.value = track
            }
        }
        override fun onTrack(transceiver: RtpTransceiver?) {
            val track = transceiver?.receiver?.track()
            if (track is VideoTrack) {
                _remoteVideoTrack.value = track
            }
        }
    }

    private open class SimpleSdpObserver(private val tag: String) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) {
            Log.w(RTC_TAG, "$tag createFailure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(RTC_TAG, "$tag setFailure: $error")
        }
    }

    companion object {
        @Volatile
        private var factoryInitialized = false

        @Synchronized
        private fun ensureFactoryInitialized(appContext: Context) {
            if (factoryInitialized) return
            val options = PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
            PeerConnectionFactory.initialize(options)
            factoryInitialized = true
        }
    }
}
