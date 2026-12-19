package com.example.callapp

import android.content.Context
import java.io.File
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

class CallManager(
    ctx: Context,
    private val room: String,
    private val onFinished: (File) -> Unit
) {
    companion object {
        wss://call-server-a3d1.onrender.com
        const val SERVER = "wss://call-server-abcd.onrender.com"
    }

    private val file = File(
        ctx.getExternalFilesDir("calls")!!.apply { mkdirs() },
        "call_${System.currentTimeMillis()}.wav"
    )
    private val rec = MixRecorder(file)
    private val pc: PeerConnection
    private val ws: WebSocket
    private var ended = false

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(ctx).createInitializationOptions()
        )
        val adm = JavaAudioDeviceModule.builder(ctx)
            .setSamplesReadyCallback { rec.addMic(it.data) }
            .setPlaybackSamplesReadyCallback { rec.addRemote(it.data) }
            .createAudioDeviceModule()
        val factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .createPeerConnectionFactory()

        val cfg = PeerConnection.RTCConfiguration(
            listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
            )
        )
        pc = factory.createPeerConnection(cfg, object : PcObs() {
            override fun onIceCandidate(c: IceCandidate) {
                send(
                    JSONObject()
                        .put("type", "ice")
                        .put("sdpMid", c.sdpMid)
                        .put("idx", c.sdpMLineIndex)
                        .put("cand", c.sdp)
                )
            }

            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                when (s) {
                    PeerConnection.IceConnectionState.CONNECTED -> rec.start()
                    PeerConnection.IceConnectionState.DISCONNECTED,
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> hangup()
                    else -> {}
                }
            }
        })!!

        val src = factory.createAudioSource(MediaConstraints())
        pc.addTrack(factory.createAudioTrack("a0", src))

        ws = OkHttpClient().newWebSocket(
            Request.Builder().url(SERVER).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    send(JSONObject().put("type", "join").put("room", room))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handle(JSONObject(text))
                }
            }
        )
    }

    private fun send(o: JSONObject) {
        ws.send(o.toString())
    }

    private fun handle(m: JSONObject) {
        when (m.getString("type")) {
            "peer-joined" -> pc.createOffer(SdpObs { sdp ->
                pc.setLocalDescription(SdpObs(), sdp!!)
                send(JSONObject().put("type", "offer").put("sdp", sdp.description))
            }, MediaConstraints())

            "offer" -> pc.setRemoteDescription(SdpObs {
                pc.createAnswer(SdpObs { sdp ->
                    pc.setLocalDescription(SdpObs(), sdp!!)
                    send(JSONObject().put("type", "answer").put("sdp", sdp.description))
                }, MediaConstraints())
            }, SessionDescription(SessionDescription.Type.OFFER, m.getString("sdp")))

            "answer" -> pc.setRemoteDescription(
                SdpObs(),
                SessionDescription(SessionDescription.Type.ANSWER, m.getString("sdp"))
            )

            "ice" -> pc.addIceCandidate(
                IceCandidate(m.getString("sdpMid"), m.getInt("idx"), m.getString("cand"))
            )
        }
    }

    @Synchronized
    fun hangup() {
        if (ended) return
        ended = true
        pc.close()
        ws.close(1000, null)
        rec.stop()
        onFinished(file)
    }
}

open class SdpObs(private val ok: (SessionDescription?) -> Unit = {}) : SdpObserver {
    override fun onCreateSuccess(s: SessionDescription?) { ok(s) }
    override fun onSetSuccess() { ok(null) }
    override fun onCreateFailure(e: String?) {}
    override fun onSetFailure(e: String?) {}
}

open class PcObs : PeerConnection.Observer {
    override fun onSignalingChange(s: PeerConnection.SignalingState) {}
    override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
    override fun onIceConnectionReceivingChange(b: Boolean) {}
    override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
    override fun onIceCandidate(c: IceCandidate) {}
    override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
    override fun onAddStream(s: MediaStream) {}
    override fun onRemoveStream(s: MediaStream) {}
    override fun onDataChannel(d: DataChannel) {}
    override fun onRenegotiationNeeded() {}
    override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
}
