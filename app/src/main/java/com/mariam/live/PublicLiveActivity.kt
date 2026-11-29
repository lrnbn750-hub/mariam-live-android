package com.mariam.live

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
    private lateinit var titleInput: EditText
    private lateinit var categorySpinner: Spinner
    private lateinit var announcementSwitch: Switch
    private var room: Room? = null
    private var renderer: TextureViewRenderer? = null
    private var rendererTrack: VideoTrack? = null
    private var streamId = ""
    private var isHost = false
    private var connected = false
    private var authToken = ""
    private var streamTitle = ""
    private var streamCategory = "chat"
    private var announcement = false

    private val categories = listOf(
        "دردشة" to "chat", "المواعدة" to "dating", "الألعاب" to "games",
        "الاهتمامات" to "interests", "عاطفية" to "emotional"
    )
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 16) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Float = 15f, color: Int = Color.WHITE) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
    }
    private fun actionButton(value: String, action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; textSize = 15f
        setOnClickListener { action() }
    }
    private fun section(value: String) = label(value, 14f, Color.rgb(224, 211, 192)).apply {
        setPadding(0, dp(15), 0, dp(7)); typeface = Typeface.DEFAULT_BOLD
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authToken = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(24, 17, 13), Color.rgb(75, 43, 25), Color.rgb(29, 22, 18)))
        }
        status = label("إعداد البث المباشر", 21f).apply {
            gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(12), 0, dp(22))
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(58)))
        setContentView(root)
        if (authToken.isBlank()) {
            status.text = "سجّل الدخول أولاً"
        } else {
            buildSettingsScreen()
            if (intent.getBooleanExtra("launch_camera_now", false)) requestHostPermissions()
        }
    }

    private fun buildSettingsScreen() {
        root.removeAllViews()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(actionButton("✕") { finish() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(label("إعداد البث المباشر", 21f).apply {
            gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(header)

        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(8), dp(4), dp(8)) }
        body.addView(section("عنوان البث"))
        titleInput = EditText(this).apply {
            hint = "اكتب عنوان البث"; setHintTextColor(Color.LTGRAY); setTextColor(Color.WHITE)
            textSize = 17f; isSingleLine = true; setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.rgb(65, 48, 37), 14)
        }
        body.addView(titleInput, LinearLayout.LayoutParams(-1, dp(54)))

        body.addView(section("تصنيف البث"))
        val options = categories.map { it.first }
        categorySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@PublicLiveActivity, android.R.layout.simple_spinner_dropdown_item, options)
            setSelection(0)
        }
        body.addView(categorySpinner, LinearLayout.LayoutParams(-1, dp(52)))

        body.addView(section("الإعلان"))
        announcementSwitch = Switch(this).apply {
            text = "إظهار البث كإعلان"
            textSize = 16f; setTextColor(Color.WHITE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        body.addView(announcementSwitch)

        body.addView(section("معاينة"))
        val preview = FrameLayout(this).apply {
            background = rounded(Color.rgb(45, 34, 27), 18)
            minimumHeight = dp(150)
        }
        val previewText = label("سيتم تشغيل الكاميرا بعد الضغط على بدء البث", 14f, Color.LTGRAY).apply {
            gravity = Gravity.CENTER; setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        preview.addView(previewText, FrameLayout.LayoutParams(-1, -1))
        body.addView(preview, LinearLayout.LayoutParams(-1, dp(155)))

        val start = actionButton("بدء البث المباشر") { requestHostPermissions() }.apply {
            textSize = 18f; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(0, 205, 183), Color.rgb(64, 183, 239))).apply { cornerRadius = dp(32).toFloat() }
        }
        val startParams = LinearLayout.LayoutParams(-1, dp(58)).apply { topMargin = dp(22) }
        body.addView(start, startParams)
        body.addView(label("أو شاهد البثوث الحالية", 14f, Color.LTGRAY).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(5))
        })
        body.addView(actionButton("تحديث قائمة البثوث") { loadStreams() })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        loadStreams()
    }

    private fun requestHostPermissions() {
        val missing = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 7201)
        else startHost()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7201 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startHost()
        else if (requestCode == 7201) Toast.makeText(this, "يلزم السماح بالكاميرا والمايك لبدء البث", Toast.LENGTH_LONG).show()
    }

    private fun loadStreams() {
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) { AuthApi.get("/api/public-live/streams", authToken) }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر تحميل البثوث"))
                list.removeAllViews()
                val streams = response.body.optJSONArray("streams")
                if (streams == null || streams.length() == 0) {
                    list.addView(label("لا توجد بثوث حالياً", 14f, Color.LTGRAY).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(12)) })
                } else for (i in 0 until streams.length()) {
                    val item = streams.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val name = item.optString("host_name", "مستخدم")
                    val title = item.optString("title")
                    val count = item.optInt("viewer_count")
                    list.addView(actionButton("🔴 $name • $title • $count مشاهد | مشاهدة") { joinStream(id) })
                }
            } catch (e: Exception) {
                if (::list.isInitialized) list.addView(label(e.message ?: "تعذر تحميل البثوث", 13f, Color.LTGRAY))
            }
        }
    }

    private fun startHost() {
        val launchedFromSharedSetup = intent.getBooleanExtra("launch_camera_now", false)
        streamTitle = if (launchedFromSharedSetup)
            intent.getStringExtra("live_title").orEmpty().ifBlank { "بث مباشر" }.take(120)
        else titleInput.text.toString().trim().ifBlank { "بث مباشر" }.take(120)
        streamCategory = if (launchedFromSharedSetup)
            intent.getStringExtra("live_category").orEmpty().ifBlank { "chat" }
        else categories[categorySpinner.selectedItemPosition.coerceIn(categories.indices)].second
        announcement = if (launchedFromSharedSetup)
            intent.getBooleanExtra("live_announcement", false)
        else announcementSwitch.isChecked
        status.text = "جارٍ إنشاء البث..."
        scope.launch {
            try {
                val payload = JSONObject().put("title", streamTitle)
                    .put("category", streamCategory).put("is_announcement", announcement)
                val created = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams", payload, authToken)
                }
                if (created.status !in 200..299) throw Exception(created.body.optString("error", "تعذر إنشاء البث"))
                streamId = created.body.optJSONObject("stream")?.optString("id").orEmpty()
                buildLiveScreen()
                connect(created.body.optString("serverUrl"), created.body.optString("participantToken"), true)
            } catch (e: Exception) {
                status.text = e.message ?: "فشل بدء البث"
            }
        }
    }

    private fun buildLiveScreen() {
        root.removeAllViews()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(actionButton("✕") { leaveAndFinish() })
        status = label("🔴 أنت على الهواء الآن", 18f).apply { gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD }
        header.addView(status, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(header)
        video = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(video, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(label(streamTitle, 17f).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)) })
        root.addView(actionButton("إنهاء البث") { leaveAndFinish() })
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
                buildLiveScreen()
                connect(joined.body.optString("serverUrl"), joined.body.optString("participantToken"), false)
            } catch (e: Exception) { status.text = e.message ?: "تعذر دخول البث" }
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
                    is RoomEvent.TrackUnsubscribed -> if (event.track === rendererTrack) runOnUiThread { clearVideo() }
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
            status.text = "🔴 أنت على الهواء الآن"
        } else status.text = "تشاهد البث المباشر"
    }

    private fun showVideo(track: VideoTrack, mirror: Boolean) {
        val liveRoom = room ?: return
        clearVideo()
        val view = TextureViewRenderer(this)
        liveRoom.initVideoRenderer(view)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        view.setMirror(mirror)
        track.addRenderer(view)
        renderer = view; rendererTrack = track
        video.addView(view, FrameLayout.LayoutParams(-1, -1))
    }

    private fun clearVideo() {
        val view = renderer ?: return
        try { rendererTrack?.removeRenderer(view) } catch (_: Exception) {}
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        try { view.release() } catch (_: Exception) {}
        renderer = null; rendererTrack = null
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
        clearVideo(); scope.cancel()
        if (connected) try { room?.disconnect() } catch (_: Exception) {}
        super.onDestroy()
    }
}
