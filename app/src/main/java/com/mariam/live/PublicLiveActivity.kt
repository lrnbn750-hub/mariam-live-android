package com.mariam.live

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.app.ActivityCompat
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.renderer.TextureViewRenderer
import livekit.org.webrtc.RendererCommon
import kotlinx.coroutines.*
import org.json.JSONObject

class PublicLiveActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var video: FrameLayout
    private lateinit var list: LinearLayout
    private var room: Room? = null
    private var renderer: TextureViewRenderer? = null
    private var rendererTrack: VideoTrack? = null
    private var streamId = ""
    private var isHost = false
    private var connected = false
    private var authToken = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authToken = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(Color.rgb(247, 249, 247))
        }
        status = TextView(this).apply {
            text = "البث العام"
            textSize = 17f
            setTextColor(Color.rgb(35, 65, 48))
            gravity = Gravity.CENTER
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(44)))
        video = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(video, LinearLayout.LayoutParams(-1, 0, 1f))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, dp(190)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(button("ابدأ بث بالكاميرا") { requestHostPermissions() }, LinearLayout.LayoutParams(0, dp(52), 1f))
        actions.addView(button("تحديث البثوث") { loadStreams() }, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(actions)
        root.addView(button("إنهاء البث / خروج") { leaveAndFinish() })
        setContentView(root)
        if (authToken.isBlank()) {
            status.text = "سجّل الدخول أولاً"
        } else {
            loadStreams()
        }
    }

    private fun requestHostPermissions() {
        val missing = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 7201)
        } else startHost()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7201 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startHost()
        else if (requestCode == 7201) status.text = "يلزم السماح بالكاميرا والمايك لبدء البث"
    }

    private fun loadStreams() {
        status.text = "جارٍ تحميل البثوث..."
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) { AuthApi.get("/api/public-live/streams", authToken) }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر تحميل البثوث"))
                list.removeAllViews()
                val streams = response.body.optJSONArray("streams")
                if (streams == null || streams.length() == 0) {
                    list.addView(TextView(this@PublicLiveActivity).apply { text = "لا توجد بثوث حالياً"; gravity = Gravity.CENTER; setPadding(0, dp(18), 0, dp(18)) })
                } else {
                    for (i in 0 until streams.length()) {
                        val item = streams.optJSONObject(i) ?: continue
                        val id = item.optString("id")
                        val name = item.optString("host_name", "مستخدم")
                        val title = item.optString("title")
                        val count = item.optInt("viewer_count")
                        list.addView(button("🔴 $name  •  $title  •  $count مشاهد  |  مشاهدة") { joinStream(id) })
                    }
                }
                status.text = "البثوث المباشرة"
            } catch (e: Exception) {
                status.text = e.message ?: "تعذر تحميل البثوث"
            }
        }
    }

    private fun startHost() {
        status.text = "جارٍ إنشاء البث..."
        scope.launch {
            try {
                val created = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams", JSONObject().put("title", "بث مباشر"), authToken)
                }
                if (created.status !in 200..299) throw Exception(created.body.optString("error", "تعذر إنشاء البث"))
                streamId = created.body.optJSONObject("stream")?.optString("id").orEmpty()
                connect(created.body.optString("serverUrl"), created.body.optString("participantToken"), true)
            } catch (e: Exception) {
                status.text = e.message ?: "فشل بدء البث"
            }
        }
    }

    private fun joinStream(id: String) {
        status.text = "جارٍ دخول البث..."
        scope.launch {
            try {
                val joined = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams/$id/join", JSONObject(), authToken)
                }
                if (joined.status !in 200..299) throw Exception(joined.body.optString("error", "تعذر دخول البث"))
                streamId = id
                connect(joined.body.optString("serverUrl"), joined.body.optString("participantToken"), false)
            } catch (e: Exception) {
                status.text = e.message ?: "تعذر دخول البث"
            }
        }
    }

    private suspend fun connect(serverUrl: String, token: String, host: Boolean) {
        isHost = host
        val liveRoom = LiveKit.create(applicationContext)
        room = liveRoom
        scope.launch {
          liveRoom.events.collect { event ->
            when (event) {
                is RoomEvent.TrackSubscribed -> {
                    val track = event.track as? VideoTrack
                    if (track != null && event.publication.source == Track.Source.CAMERA) runOnUiThread { showVideo(track, false) }
                }
                is RoomEvent.TrackUnsubscribed -> {
                    if (event.track === rendererTrack) runOnUiThread { clearVideo() }
                }
                else -> Unit
            }
          }
        }
        liveRoom.connect(serverUrl, token)
        connected = true
        if (host) {
            liveRoom.localParticipant.setMicrophoneEnabled(true)
            liveRoom.localParticipant.setCameraEnabled(true)
            val localTrack = liveRoom.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
            if (localTrack != null) showVideo(localTrack, true)
            status.text = "أنت على الهواء الآن"
        } else {
            status.text = "تشاهد البث المباشر"
        }
    }

    private fun showVideo(track: VideoTrack, mirror: Boolean) {
        val liveRoom = room ?: return
        clearVideo()
        val view = TextureViewRenderer(this)
        liveRoom.initVideoRenderer(view)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        view.setMirror(mirror)
        track.addRenderer(view)
        renderer = view
        rendererTrack = track
        video.addView(view, FrameLayout.LayoutParams(-1, -1))
    }

    private fun clearVideo() {
        val view = renderer ?: return
        try { rendererTrack?.removeRenderer(view) } catch (_: Exception) {}
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        try { view.release() } catch (_: Exception) {}
        renderer = null
        rendererTrack = null
    }

    private fun leaveAndFinish() {
        scope.launch {
            val id = streamId
            try {
                if (isHost && id.isNotBlank()) withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams/$id/end", JSONObject(), authToken)
                } else if (id.isNotBlank()) withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams/$id/leave", JSONObject(), authToken)
                }
            } catch (_: Exception) {}
            try { room?.disconnect() } catch (_: Exception) {}
            finish()
        }
    }

    override fun onDestroy() {
        clearVideo()
        scope.cancel()
        if (connected) {
            try { room?.disconnect() } catch (_: Exception) {}
        }
        super.onDestroy()
    }
}
