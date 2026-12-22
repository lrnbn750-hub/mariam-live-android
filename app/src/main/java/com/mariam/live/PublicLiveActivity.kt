package com.mariam.live

import com.mariam.live.data.GiftRepository
import com.mariam.live.model.Gift

// Complete uploaded camera-live activity source.

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.VideoPreset169
import io.livekit.android.room.track.VideoPreset43
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.*
import livekit.org.webrtc.RendererCommon
import livekit.org.webrtc.EglBase
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import livekit.org.webrtc.TextureBufferImpl
import livekit.org.webrtc.VideoFrame
import livekit.org.webrtc.VideoProcessor
import livekit.org.webrtc.VideoSink
import livekit.org.webrtc.YuvConverter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject

class PublicLiveActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var video: FrameLayout
    private lateinit var list: LinearLayout
    private lateinit var titleInput: EditText
    private lateinit var categorySpinner: Spinner
    private lateinit var announcementSwitch: Switch
    private var room: Room? = null
    private var pkRoom: Room? = null
    private var pkVideoContainer: FrameLayout? = null
    private var pkRenderer: TextureViewRenderer? = null
    private var pkRendererTrack: VideoTrack? = null
    private var pkConnectedMatchId = ""
    private var liveVideoEglBase: EglBase? = null
    private var beautyProcessor: ProBeautyVideoProcessor? = null
    private var hostCameraTrack: LocalVideoTrack? = null
    private var renderer: TextureViewRenderer? = null
    private var rendererTrack: VideoTrack? = null
    private var streamId = ""
    private var isHost = false
    private var connected = false
    private var authToken = ""
    private var streamTitle = ""
    private var streamCategory = "chat"
    private var announcement = false
    private var hostName = ""
    private var hostUserId = ""
    private var hostPublicId = ""
    private var hostAvatarUrl = ""
    private var lastTopViewers = JSONArray()
    private var useFrontCamera = true
    private var micMuted = false
    private var cameraDisabled = false
    // Beauty + look state (persisted in SharedPreferences, applied live to the GPU processor)
    private var bOn = true
    private var bSmooth = 0.45f
    private var bWhiten = 0.20f
    private var bRosy = 0.12f
    private var bSharp = 0.25f
    private var bBright = 0f
    private var lookId = 1 // see Looks.all: 0 natural, 1 warm, 2 cool, 3 rose, 4+ new looks
    private var lookIntensity = 1f
    private var startRequested = false
    private var previewStartButton: View? = null
    private var leaving = false
    private var livePollingJob: Job? = null
    private var heartbeatJob: Job? = null
    private var heartbeatFailures = 0
    private var activityInForeground = false
    private var giftPollingJob: Job? = null
    private val giftRepository = GiftRepository()
    private var lastPublicGiftEventId = 0L
    private var publicGiftFeedInitialized = false
    private var pkPollingJob: Job? = null
    private var pkMatchId = ""

    // ---- live screen views ----
    private lateinit var viewerCountLabel: TextView
    private lateinit var likesCountLabel: TextView
    private lateinit var trendPointsLabel: TextView
    private lateinit var beansLabel: TextView
    private lateinit var commentsList: LinearLayout
    private lateinit var commentsScroll: ScrollView
    private lateinit var commentInput: EditText
    private lateinit var topViewers: LinearLayout
    private var composerRow: View? = null
    private var composerPrompt: TextView? = null
    private var commentSendButton: TextView? = null
    private var composerExpanded = false
    private var viewerComposerActions: List<View> = emptyList()
    private var overlay: FrameLayout? = null
    private var likeAnchor: View? = null
    private var regionRankChip: View? = null
    private var regionRankLabel: TextView? = null
    private var likesProgressLabel: TextView? = null
    private var likesTrack: FrameLayout? = null
    private var likesFill: View? = null
    private var supportersRow: LinearLayout? = null

    // ---- live state ----
    private val seenIds = HashSet<String>()
    private var firstPollDone = false
    private var lastLikes = -1
    private var lastMessagesKey = ""
    private val entryQueue = ArrayDeque<Pair<String, Int>>()
    private var bannerShowing = false

    private val hostPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        // RequestMultiplePermissions may return only the permissions that were
        // requested. Camera can already be granted by RoomSetupActivity, so do
        // not treat a missing CAMERA key in the result map as a denial.
        if (hasHostPermissions()) {
            continueAfterHostPermissions()
        } else {
            showHostPermissionRetry()
        }
    }

    private val categories = listOf(
        "دردشة" to "chat", "المواعدة" to "dating", "الألعاب" to "games",
        "الاهتمامات" to "interests", "عاطفية" to "emotional"
    )

    // ================= Design tokens =================
    private val GLASS = 0x66000000.toInt()
    private val GOLD = 0xFFFFC83D.toInt()
    private val CYAN = 0xFF00E5CC.toInt()
    private val CYAN_SOFT = 0xFF7FE3E8.toInt()
    private val PINK = 0xFFFF4F81.toInt()
    private val ENTRY_SUFFIX = "is coming!"
    private val SYSTEM_NOTICE =
        "مرحباً بك في البث. يرجى الالتزام بقواعد المجتمع، وعند مواجهة أي انتهاكات يرجى الإبلاغ عن المحتوى على الفور."
    private val avatarPalette = intArrayOf(
        0xFF5C6BC0.toInt(), 0xFF26A69A.toInt(), 0xFFEF6C00.toInt(),
        0xFFAB47BC.toInt(), 0xFF42A5F5.toInt(), 0xFFEC407A.toInt()
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 16) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun pillBg(color: Int, radius: Int = 24, stroke: Int = 0, strokeDp: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (strokeDp > 0) setStroke(dp(strokeDp), stroke)
    }
    private fun ovalBg(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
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
    private fun notify(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        if (::status.isInitialized) { status.text = msg; status.visibility = View.VISIBLE }
    }
    private fun comingSoon() = Toast.makeText(this, "قريباً", Toast.LENGTH_SHORT).show()

    private fun avatar(name: String, sizeDp: Int, ring: Int = 0, ringDp: Int = 0) = TextView(this).apply {
        text = name.trim().take(1).uppercase()
        gravity = Gravity.CENTER; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        textSize = sizeDp * 0.36f
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(avatarPalette[(name.hashCode() and 0x7fffffff) % avatarPalette.size])
            if (ringDp > 0) setStroke(dp(ringDp), ring)
        }
    }

    private fun profileAvatar(name: String, url: String, sizeDp: Int, ring: Int = 0, ringDp: Int = 0): FrameLayout {
        val frame = FrameLayout(this)
        frame.addView(avatar(name, sizeDp, ring, ringDp), FrameLayout.LayoutParams(-1, -1))
        if (url.isBlank()) return frame
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = ovalBg(Color.TRANSPARENT)
            clipToOutline = true
            visibility = View.INVISIBLE
        }
        frame.addView(image, FrameLayout.LayoutParams(-1, -1))
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    val connection = java.net.URL(url).openConnection().apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    connection.getInputStream().use { BitmapFactory.decodeStream(it) }
                } catch (_: Exception) { null }
            }
            if (bitmap != null && !isFinishing) {
                image.setImageBitmap(bitmap)
                image.visibility = View.VISIBLE
            }
        }
        return frame
    }

    private fun iconButton(kind: Ic, box: Int, icon: Int, bg: Int = 0, tint: Int = Color.WHITE, onClick: () -> Unit): FrameLayout =
        FrameLayout(this).apply {
            if (bg != 0) background = ovalBg(bg)
            addView(IconView(kind, tint), FrameLayout.LayoutParams(dp(icon), dp(icon), Gravity.CENTER))
            setOnClickListener { onClick() }
        }

    // ================= Vector icons (drawn in code, no assets needed) =================
    private enum class Ic { CLOSE, MENU, CHAT, GIFT, CHEST, LINK, WAND, HEART, LIPS, PLUS, COIN, EMOJI, FLAME, BACK, HOME, CROWN, CHEVRON_UP, BARS, DIAMOND, FLIP }

    private inner class IconView(private val kind: Ic, private val tint: Int = Color.WHITE) : View(this@PublicLiveActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val s = minOf(width, height).toFloat()
            c.save(); c.translate((width - s) / 2f, (height - s) / 2f)
            fun x(v: Float) = v * s
            fun stroke(color: Int, w: Float) {
                p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = w * s
                p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = color
            }
            fun fill(color: Int) { p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL; p.color = color }
            fun star(cx: Float, cy: Float, r: Float) {
                val path = Path().apply {
                    moveTo(x(cx), x(cy - r)); quadTo(x(cx), x(cy), x(cx + r), x(cy))
                    quadTo(x(cx), x(cy), x(cx), x(cy + r)); quadTo(x(cx), x(cy), x(cx - r), x(cy))
                    quadTo(x(cx), x(cy), x(cx), x(cy - r)); close()
                }
                c.drawPath(path, p)
            }
            when (kind) {
                Ic.CLOSE -> {
                    stroke(tint, .09f)
                    c.drawLine(x(.24f), x(.24f), x(.76f), x(.76f), p); c.drawLine(x(.76f), x(.24f), x(.24f), x(.76f), p)
                }
                Ic.MENU -> {
                    stroke(tint, .08f)
                    for (y in listOf(.32f, .5f, .68f)) c.drawLine(x(.2f), x(y), x(.8f), x(y), p)
                }
                Ic.CHAT -> {
                    stroke(tint, .07f)
                    c.drawCircle(x(.5f), x(.46f), x(.34f), p)
                    c.drawPath(Path().apply { moveTo(x(.3f), x(.72f)); lineTo(x(.2f), x(.9f)); lineTo(x(.44f), x(.79f)) }, p)
                    fill(tint)
                    for (dx in listOf(.36f, .5f, .64f)) c.drawCircle(x(dx), x(.46f), x(.035f), p)
                }
                Ic.GIFT -> {
                    fill(0xFFFF5C9A.toInt()); c.drawRoundRect(RectF(x(.2f), x(.46f), x(.8f), x(.88f)), x(.05f), x(.05f), p)
                    fill(0xFFFF8FBA.toInt()); c.drawRoundRect(RectF(x(.14f), x(.32f), x(.86f), x(.5f)), x(.05f), x(.05f), p)
                    fill(0xFFFFD36B.toInt()); c.drawRect(x(.45f), x(.32f), x(.55f), x(.88f), p)
                    stroke(0xFFFFD36B.toInt(), .06f)
                    c.drawCircle(x(.37f), x(.23f), x(.09f), p); c.drawCircle(x(.63f), x(.23f), x(.09f), p)
                    fill(0xFFB388FF.toInt()); star(.84f, .2f, .1f); star(.14f, .12f, .07f)
                }
                Ic.CHEST -> {
                    fill(0xFFFF9800.toInt()); c.drawRoundRect(RectF(x(.12f), x(.34f), x(.88f), x(.84f)), x(.08f), x(.08f), p)
                    fill(0xFFFFC107.toInt()); c.drawRoundRect(RectF(x(.12f), x(.22f), x(.88f), x(.46f)), x(.1f), x(.1f), p)
                    fill(0xFFFFF3C4.toInt()); c.drawRoundRect(RectF(x(.44f), x(.4f), x(.56f), x(.6f)), x(.03f), x(.03f), p)
                    stroke(0xFFE65100.toInt(), .035f); c.drawLine(x(.12f), x(.5f), x(.88f), x(.5f), p)
                }
                Ic.LINK -> {
                    stroke(if (tint == Color.WHITE) 0xFF1DE9D0.toInt() else tint, .09f)
                    c.drawCircle(x(.36f), x(.5f), x(.2f), p); c.drawCircle(x(.64f), x(.5f), x(.2f), p)
                }
                Ic.WAND -> {
                    stroke(tint, .07f); c.drawLine(x(.18f), x(.84f), x(.62f), x(.4f), p)
                    fill(tint); star(.72f, .28f, .16f); star(.3f, .28f, .08f); star(.82f, .64f, .08f)
                }
                Ic.HEART -> {
                    fill(tint)
                    c.drawPath(Path().apply {
                        moveTo(x(.5f), x(.86f)); cubicTo(x(.04f), x(.55f), x(.14f), x(.1f), x(.5f), x(.32f))
                        cubicTo(x(.86f), x(.1f), x(.96f), x(.55f), x(.5f), x(.86f)); close()
                    }, p)
                }
                Ic.LIPS -> {
                    fill(0xFFE5173F.toInt())
                    c.drawPath(Path().apply {
                        moveTo(x(.1f), x(.5f)); cubicTo(x(.3f), x(.26f), x(.42f), x(.32f), x(.5f), x(.4f))
                        cubicTo(x(.58f), x(.32f), x(.7f), x(.26f), x(.9f), x(.5f)); cubicTo(x(.7f), x(.57f), x(.3f), x(.57f), x(.1f), x(.5f)); close()
                    }, p)
                    fill(0xFFFF4B6E.toInt())
                    c.drawPath(Path().apply {
                        moveTo(x(.1f), x(.5f)); cubicTo(x(.3f), x(.57f), x(.7f), x(.57f), x(.9f), x(.5f))
                        cubicTo(x(.8f), x(.8f), x(.2f), x(.8f), x(.1f), x(.5f)); close()
                    }, p)
                }
                Ic.PLUS -> {
                    stroke(tint, .12f); c.drawLine(x(.5f), x(.2f), x(.5f), x(.8f), p); c.drawLine(x(.2f), x(.5f), x(.8f), x(.5f), p)
                }
                Ic.COIN -> {
                    fill(0xFFFFB300.toInt()); c.drawCircle(x(.5f), x(.5f), x(.44f), p)
                    stroke(0xFFFFE082.toInt(), .07f); c.drawCircle(x(.5f), x(.5f), x(.28f), p)
                }
                Ic.EMOJI -> {
                    stroke(tint, .06f); c.drawCircle(x(.5f), x(.5f), x(.38f), p)
                    c.drawArc(RectF(x(.3f), x(.4f), x(.7f), x(.7f)), 20f, 140f, false, p)
                    fill(tint); c.drawCircle(x(.38f), x(.42f), x(.04f), p); c.drawCircle(x(.62f), x(.42f), x(.04f), p)
                }
                Ic.FLAME -> {
                    fill(0xFFFFC107.toInt())
                    c.drawPath(Path().apply {
                        moveTo(x(.5f), x(.08f)); cubicTo(x(.56f), x(.35f), x(.86f), x(.45f), x(.78f), x(.7f))
                        cubicTo(x(.72f), x(.92f), x(.28f), x(.92f), x(.22f), x(.7f)); cubicTo(x(.18f), x(.5f), x(.4f), x(.45f), x(.5f), x(.08f)); close()
                    }, p)
                }
                Ic.BACK -> {
                    stroke(tint, .09f)
                    c.drawPath(Path().apply { moveTo(x(.62f), x(.22f)); lineTo(x(.36f), x(.5f)); lineTo(x(.62f), x(.78f)) }, p)
                }
                Ic.HOME -> {
                    stroke(tint, .07f)
                    c.drawPath(Path().apply { moveTo(x(.12f), x(.48f)); lineTo(x(.5f), x(.16f)); lineTo(x(.88f), x(.48f)) }, p)
                    c.drawPath(Path().apply { moveTo(x(.24f), x(.4f)); lineTo(x(.24f), x(.84f)); lineTo(x(.76f), x(.84f)); lineTo(x(.76f), x(.4f)) }, p)
                    fill(tint)
                    c.drawPath(Path().apply { moveTo(x(.44f), x(.52f)); lineTo(x(.44f), x(.74f)); lineTo(x(.62f), x(.63f)); close() }, p)
                }
                Ic.CROWN -> {
                    fill(GOLD)
                    c.drawPath(Path().apply {
                        moveTo(x(.12f), x(.78f)); lineTo(x(.1f), x(.3f)); lineTo(x(.32f), x(.5f)); lineTo(x(.5f), x(.18f))
                        lineTo(x(.68f), x(.5f)); lineTo(x(.9f), x(.3f)); lineTo(x(.88f), x(.78f)); close()
                    }, p)
                }
                Ic.CHEVRON_UP -> {
                    stroke(tint, .1f)
                    c.drawPath(Path().apply { moveTo(x(.26f), x(.62f)); lineTo(x(.5f), x(.38f)); lineTo(x(.74f), x(.62f)) }, p)
                }
                Ic.BARS -> {
                    fill(GOLD)
                    c.drawRect(x(.18f), x(.5f), x(.34f), x(.82f), p); c.drawRect(x(.42f), x(.26f), x(.58f), x(.82f), p); c.drawRect(x(.66f), x(.4f), x(.82f), x(.82f), p)
                }
                Ic.DIAMOND -> {
                    fill(if (tint == Color.WHITE) 0xFF4DD0E1.toInt() else tint)
                    c.drawPath(Path().apply {
                        moveTo(x(.5f), x(.9f)); lineTo(x(.08f), x(.4f)); lineTo(x(.26f), x(.12f)); lineTo(x(.74f), x(.12f)); lineTo(x(.92f), x(.4f)); close()
                    }, p)
                }
                Ic.FLIP -> {
                    stroke(tint, .07f); c.drawArc(RectF(x(.2f), x(.2f), x(.8f), x(.8f)), 200f, 240f, false, p)
                    fill(tint)
                    c.drawPath(Path().apply { moveTo(x(.84f), x(.14f)); lineTo(x(.88f), x(.44f)); lineTo(x(.58f), x(.34f)); close() }, p)
                }
            }
            c.restore()
        }
    }

    // ================= Lifecycle =================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("MariamLive", MODE_PRIVATE)
        authToken = prefs.getString("token", "").orEmpty()
        loadBeautyPrefs()
        root = LinearLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(24, 17, 13), Color.rgb(75, 43, 25), Color.rgb(29, 22, 18)))
        }
        // No second "live setup" page: show only a minimal startup state
        // while Android permissions / stream connection are being prepared.
        root.setBackgroundColor(Color.BLACK)
        status = label("جارٍ بدء البث...", 16f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(status, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        if (authToken.isBlank()) {
            Toast.makeText(this, "سجّل الدخول أولاً", Toast.LENGTH_LONG).show()
            finish()
        } else {
            streamTitle = intent.getStringExtra("live_title").orEmpty().ifBlank { "بث مباشر" }.take(120)
            streamCategory = intent.getStringExtra("live_category").orEmpty().ifBlank { "chat" }
            announcement = intent.getBooleanExtra("live_announcement", false)
            val publicStreamId = intent.getStringExtra("public_stream_id").orEmpty()
            hostName = intent.getStringExtra("host_name").orEmpty()
                .ifBlank { prefs.getString("display_name", "").orEmpty() }.ifBlank { "أنا" }
            if (publicStreamId.isNotBlank()) {
                // Open an existing public stream as a viewer; do not start a camera broadcast.
                streamTitle = intent.getStringExtra("live_title").orEmpty()
                joinStream(publicStreamId, hostName)
            } else if (intent.getBooleanExtra("launch_camera_now", false)) {
                // The setup screen already collected the title/category.
                // Do not show the intermediate camera-preview page.
                requestHostPermissions()
            } else {
                // The preview screen is built after permissions are granted (see showHostPreview).
                requestHostPermissions()
            }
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

        body.addView(section("تحسين مظهر الكاميرا"))
        val beautyAction = actionButton("✦  التجميل والفلاتر") {
            showBeautyStudio(1)
        }.apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF263C50.toInt(), 0xFF176B70.toInt())
            ).apply { cornerRadius = dp(16).toFloat() }
        }
        body.addView(beautyAction, LinearLayout.LayoutParams(-1, dp(50)))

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

    private fun hasHostPermissions(): Boolean =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun continueAfterHostPermissions() {
        if (intent.getBooleanExtra("launch_camera_now", false)) {
            startHost()
        } else {
            showHostPreview()
        }
    }

    private fun showHostPermissionRetry() {
        status.text = "نحتاج إذن الكاميرا والمايك لبدء البث"
        AlertDialog.Builder(this)
            .setTitle("الأذونات مطلوبة")
            .setMessage("اسمح باستخدام الكاميرا والمايك حتى يبدأ البث.")
            .setPositiveButton("إعادة المحاولة") { _, _ -> requestHostPermissions() }
            .setNegativeButton("إغلاق") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun requestHostPermissions() {
        val missing = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            hostPermissionLauncher.launch(missing.toTypedArray())
        } else {
            continueAfterHostPermissions()
        }
    }

    // ================= Pre-live camera screen (WYSIWYG: shows the real processed output) =================
    private var previewLookRefresh: (() -> Unit)? = null

    private fun buildCameraPreviewScreen() {
        root.removeAllViews()
        root.setPadding(0, 0, 0, 0)
        root.setBackgroundColor(Color.BLACK)
        startRequested = false
        val frame = FrameLayout(this)
        video = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        frame.addView(video, FrameLayout.LayoutParams(-1, -1))
        frame.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x99000000.toInt(), Color.TRANSPARENT, Color.TRANSPARENT, 0xDD000000.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))

        status = label("جارٍ تجهيز الكاميرا...", 14f).apply {
            gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)); background = pillBg(GLASS, 18)
        }
        frame.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // ---- top bar ----
        val topBar = FrameLayout(this)
        topBar.addView(iconButton(Ic.CLOSE, 44, 24, GLASS) { finish() },
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(12) })
        topBar.addView(label(streamTitle, 14f).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; maxLines = 1; maxWidth = dp(200)
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), 0, dp(16), 0); background = pillBg(GLASS, 20)
        }, FrameLayout.LayoutParams(-2, dp(36), Gravity.CENTER))
        frame.addView(topBar, FrameLayout.LayoutParams(-1, dp(64), Gravity.TOP))

        // ---- right rail (flip / beauty / filters) ----
        val rail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        fun railItem(kind: Ic, text: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener { action() }
            }
            item.addView(iconButton(kind, 46, 26, GLASS) { action() }, LinearLayout.LayoutParams(dp(46), dp(46)))
            item.addView(label(text, 11f).apply { gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) })
            rail.addView(item, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(14) })
        }
        railItem(Ic.FLIP, "قلب") { flipCamera() }
        railItem(Ic.WAND, "تجميل") { showBeautyStudio(1) }
        railItem(Ic.EMOJI, "فلاتر") { showBeautyStudio(0) }
        frame.addView(rail, FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(10) })

        // ---- countdown overlay ----
        val countdown = TextView(this).apply {
            textSize = 96f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; visibility = View.GONE
            setShadowLayer(14f, 0f, 4f, 0x88000000.toInt())
        }
        frame.addView(countdown, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // ---- bottom: quick looks + start ----
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(10), dp(18), dp(22))
        }
        val (strip, refresh) = buildLookStrip(52)
        previewLookRefresh = refresh
        bottom.addView(strip, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        val start = actionButton("بدء البث المباشر") {
            if (startRequested || hostCameraTrack == null) return@actionButton
            startRequested = true
            scope.launch {
                countdown.visibility = View.VISIBLE
                for (n in 3 downTo 1) {
                    countdown.text = n.toString()
                    countdown.scaleX = 1.6f; countdown.scaleY = 1.6f; countdown.alpha = 0f
                    countdown.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(350).start()
                    delay(900)
                }
                countdown.visibility = View.GONE
                startHost()
            }
        }.apply {
            textSize = 18f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF00E5A8.toInt(), 0xFF00C2FF.toInt())).apply { cornerRadius = dp(30).toFloat() }
            isEnabled = false; alpha = 0.5f
        }
        previewStartButton = start
        bottom.addView(start, LinearLayout.LayoutParams(-1, dp(56)))
        frame.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.setPadding(0, sys.top, 0, 0)
            bottom.setPadding(dp(18), dp(10), dp(18), dp(22) + sys.bottom)
            insets
        }
        root.addView(frame, LinearLayout.LayoutParams(-1, -1))
        ViewCompat.requestApplyInsets(frame)
    }

    private fun showHostPreview() {
        buildCameraPreviewScreen()
        scope.launch {
            try {
                ensureHostPipeline()
                status.visibility = View.GONE
                previewStartButton?.apply { isEnabled = true; alpha = 1f }
            } catch (e: Exception) {
                notify("تعذر تشغيل الكاميرا")
            }
        }
    }

    // ================= Camera / LiveKit pipeline =================
    private fun ensureRoom(): Room {
        room?.let { return it }
        // Initialize WebRTC before creating the EGL context used by both components.
        LiveKit.init(applicationContext)
        val sharedEgl = liveVideoEglBase ?: EglBase.create().also { liveVideoEglBase = it }
        val liveRoom = LiveKit.create(
            applicationContext,
            overrides = LiveKitOverrides(eglBase = sharedEgl),
        )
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
        return liveRoom
    }

    /** Creates the one custom camera track (with the beauty processor). Safe to call repeatedly. */
    private fun ensureHostPipeline(): LocalVideoTrack {
        hostCameraTrack?.let { return it }
        val liveRoom = ensureRoom()
        val egl = liveVideoEglBase ?: throw IllegalStateException("EGL not ready")
        val processor = beautyProcessor ?: ProBeautyVideoProcessor(
            egl, initialStrength = bSmooth, initialFilter = lookId
        ).also {
            applyBeautyTo(it)
            beautyProcessor = it
        }
        val track = liveRoom.localParticipant.createVideoTrack(
            name = "BAK-LIVE-CAMERA",
            options = LocalVideoTrackOptions(
                position = if (useFrontCamera) CameraPosition.FRONT else CameraPosition.BACK,
                // 4:3 capture retains more vertical sensor area for portrait selfie framing.
                captureParams = VideoPreset43.H720.capture,
            ),
            videoProcessor = processor,
        )
        beautyProcessor = processor
        hostCameraTrack = track
        track.start()
        track.startCapture()
        if (::video.isInitialized) showVideo(track, true)
        return track
    }

    private fun flipCamera() {
        val track = hostCameraTrack ?: return
        useFrontCamera = !useFrontCamera
        try {
            track.switchCamera(position = if (useFrontCamera) CameraPosition.FRONT else CameraPosition.BACK)
        } catch (_: Exception) {
            useFrontCamera = !useFrontCamera
            Toast.makeText(this, "تعذر قلب الكاميرا", Toast.LENGTH_SHORT).show()
        }
    }

    // ================= Beauty / looks state =================
    private fun loadBeautyPrefs() {
        val p = getSharedPreferences("MariamLive", MODE_PRIVATE)
        bOn = p.getBoolean("pb_on", true)
        bSmooth = p.getFloat("pb_smooth", 0.45f)
        bWhiten = p.getFloat("pb_whiten", 0.20f)
        bRosy = p.getFloat("pb_rosy", 0.12f)
        bSharp = p.getFloat("pb_sharp", 0.25f)
        bBright = p.getFloat("pb_bright", 0f)
        lookId = p.getInt("pb_look", 1)
        lookIntensity = p.getFloat("pb_look_int", 1f)
    }

    private fun saveBeautyPrefs() {
        getSharedPreferences("MariamLive", MODE_PRIVATE).edit()
            .putBoolean("pb_on", bOn).putFloat("pb_smooth", bSmooth).putFloat("pb_whiten", bWhiten)
            .putFloat("pb_rosy", bRosy).putFloat("pb_sharp", bSharp).putFloat("pb_bright", bBright)
            .putInt("pb_look", lookId).putFloat("pb_look_int", lookIntensity).apply()
    }

    private fun applyBeautyTo(p: ProBeautyVideoProcessor) {
        p.enabled = bOn; p.smooth = bSmooth; p.whiten = bWhiten; p.rosy = bRosy
        p.sharpen = bSharp; p.brightness = bBright
        p.filterMode = lookId; p.filterIntensity = lookIntensity
    }

    private fun selectLook(id: Int) {
        lookId = id
        beautyProcessor?.filterMode = id
        saveBeautyPrefs()
    }

    private fun swatchBg(look: LookPreset, selected: Boolean) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(look.swatchA, look.swatchB)).apply {
            cornerRadius = dp(14).toFloat()
            if (selected) setStroke(dp(3), CYAN) else setStroke(dp(1), 0x33FFFFFF)
        }

    /** Horizontal strip of look swatches. Returns the view and a refresh() to resync the selection ring. */
    private fun buildLookStrip(sizeDp: Int, textColor: Int = Color.WHITE): Pair<HorizontalScrollView, () -> Unit> {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        val swatches = ArrayList<Pair<Int, View>>()
        val refresh = { swatches.forEach { (id, v) -> v.background = swatchBg(Looks.byId(id), id == lookId) } }
        Looks.all.forEach { look ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(5), 0, dp(5), 0)
            }
            val sw = View(this).apply { background = swatchBg(look, look.id == lookId) }
            item.addView(sw, LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)))
            item.addView(label(look.nameAr, 11f, textColor).apply {
                gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(4), 0, 0)
            })
            item.setOnClickListener { selectLook(look.id); refresh() }
            swatches.add(look.id to sw)
            row.addView(item)
        }
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
        return scroll to refresh
    }

    private fun sliderRow(title: String, progress: Int, valueText: (Int) -> String, onChange: (Int) -> Unit): Pair<View, SeekBar> {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(2)) }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(label(title, 13f), LinearLayout.LayoutParams(0, -2, 1f))
        val value = label(valueText(progress), 12f, CYAN_SOFT)
        head.addView(value)
        val seek = SeekBar(this).apply {
            max = 100; this.progress = progress
            progressTintList = ColorStateList.valueOf(CYAN)
            thumbTintList = ColorStateList.valueOf(CYAN)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                    value.text = valueText(p); onChange(p)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = saveBeautyPrefs()
            })
        }
        box.addView(head); box.addView(seek)
        return box to seek
    }

    /**
     * Opens the same GPU beauty pipeline used by the live camera.
     * It can be prepared from setup before capture starts; selected values
     * are persisted and applied when the camera track is created.
     */
    private fun showBeautyStudio(startTab: Int = 0) {
        val processor = beautyProcessor ?: run {
            try {
                ensureRoom()
                val egl = liveVideoEglBase ?: throw IllegalStateException("EGL not ready")
                ProBeautyVideoProcessor(egl, initialStrength = bSmooth, initialFilter = lookId).also {
                    applyBeautyTo(it)
                    beautyProcessor = it
                }
            } catch (_: Exception) {
                Toast.makeText(this, "تعذر تجهيز أدوات التجميل", Toast.LENGTH_SHORT).show()
                return
            }
        }
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val rad = dp(24).toFloat()
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(14), dp(10), dp(14), dp(20))
            background = GradientDrawable().apply {
                setColor(0xEE121216.toInt()); cornerRadii = floatArrayOf(rad, rad, rad, rad, 0f, 0f, 0f, 0f)
            }
        }
        sheet.addView(View(this).apply { background = pillBg(0x55FFFFFF, 3) },
            LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(10) })

        // ---------- panes ----------
        val looksPane = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val (strip, stripRefresh) = buildLookStrip(60)
        looksPane.addView(strip, LinearLayout.LayoutParams(-1, -2))
        val (intensityRow, _) = sliderRow("شدة الفلتر", (lookIntensity * 100).toInt(), { "$it%" }) {
            lookIntensity = it / 100f; processor.filterIntensity = lookIntensity
        }
        looksPane.addView(intensityRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val beautyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val onRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        onRow.addView(label("تفعيل التجميل", 14f).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        onRow.addView(Switch(this).apply {
            isChecked = bOn
            setOnCheckedChangeListener { _, on -> bOn = on; processor.enabled = on; saveBeautyPrefs() }
        })
        beautyList.addView(onRow, LinearLayout.LayoutParams(-1, dp(40)))

        val seeks = ArrayList<SeekBar>()
        fun addSlider(title: String, init: Int, text: (Int) -> String, change: (Int) -> Unit) {
            val (v, s) = sliderRow(title, init, text, change)
            seeks.add(s); beautyList.addView(v, LinearLayout.LayoutParams(-1, -2))
        }
        // quick presets (smooth, whiten, rosy, sharp)
        val presets = listOf(
            "طبيعي" to floatArrayOf(0.30f, 0.10f, 0.08f, 0.30f),
            "ناعم" to floatArrayOf(0.55f, 0.22f, 0.12f, 0.25f),
            "ساحر" to floatArrayOf(0.75f, 0.35f, 0.22f, 0.20f),
        )
        val presetRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        presets.forEach { (name, v) ->
            presetRow.addView(label(name, 13f).apply {
                gravity = Gravity.CENTER; background = pillBg(0x33FFFFFF, 18)
                setOnClickListener {
                    seeks[0].progress = (v[0] * 100).toInt(); seeks[1].progress = (v[1] * 100).toInt()
                    seeks[2].progress = (v[2] * 100).toInt(); seeks[3].progress = (v[3] * 100).toInt()
                    saveBeautyPrefs()
                }
            }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(8); topMargin = dp(4); bottomMargin = dp(4) })
        }
        beautyList.addView(presetRow, LinearLayout.LayoutParams(-1, -2))
        addSlider("تنعيم البشرة", (bSmooth * 100).toInt(), { "$it%" }) { bSmooth = it / 100f; processor.smooth = bSmooth }
        addSlider("تفتيح البشرة", (bWhiten * 100).toInt(), { "$it%" }) { bWhiten = it / 100f; processor.whiten = bWhiten }
        addSlider("لمسة الخدود", (bRosy * 100).toInt(), { "$it%" }) { bRosy = it / 100f; processor.rosy = bRosy }
        addSlider("وضوح الصورة", (bSharp * 100).toInt(), { "$it%" }) { bSharp = it / 100f; processor.sharpen = bSharp }
        addSlider("الإضاءة", ((bBright + 0.15f) / 0.30f * 100).toInt(), { "${it - 50}" }) {
            bBright = it / 100f * 0.30f - 0.15f; processor.brightness = bBright
        }
        val beautyPane = ScrollView(this).apply { addView(beautyList) }

        // ---------- header (tabs / flip / reset) ----------
        val content = FrameLayout(this)
        content.addView(looksPane, FrameLayout.LayoutParams(-1, -2))
        content.addView(beautyPane, FrameLayout.LayoutParams(-1, dp(300)))
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val tabLooks = label("الفلاتر", 15f)
        val tabBeauty = label("التجميل", 15f)
        fun selectTab(i: Int) {
            looksPane.visibility = if (i == 0) View.VISIBLE else View.GONE
            beautyPane.visibility = if (i == 1) View.VISIBLE else View.GONE
            listOf(tabLooks to 0, tabBeauty to 1).forEach { (tv, idx) ->
                val on = idx == i
                tv.setTextColor(if (on) CYAN else 0x99FFFFFF.toInt())
                tv.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                tv.background = if (on) pillBg(0x2200E5CC, 18) else null
            }
        }
        tabLooks.setOnClickListener { selectTab(0) }
        tabBeauty.setOnClickListener { selectTab(1) }
        listOf(tabLooks, tabBeauty).forEach {
            it.gravity = Gravity.CENTER; it.setPadding(dp(16), 0, dp(16), 0)
            header.addView(it, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(6) })
        }
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        header.addView(iconButton(Ic.FLIP, 36, 20, 0x33FFFFFF) { flipCamera() },
            LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(8) })
        header.addView(label("إعادة ضبط", 12f, 0xB3FFFFFF.toInt()).apply {
            gravity = Gravity.CENTER; setPadding(dp(10), 0, dp(10), 0); background = pillBg(0x22FFFFFF, 16)
            setOnClickListener {
                bOn = true; bSmooth = 0.45f; bWhiten = 0.20f; bRosy = 0.12f; bSharp = 0.25f; bBright = 0f
                lookId = 1; lookIntensity = 1f
                applyBeautyTo(processor); saveBeautyPrefs()
                dialog.dismiss(); showBeautyStudio(if (beautyPane.visibility == View.VISIBLE) 1 else 0)
            }
        }, LinearLayout.LayoutParams(-2, dp(32)))
        sheet.addView(header, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })
        sheet.addView(content, LinearLayout.LayoutParams(-1, -2))
        selectTab(startTab)

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener { saveBeautyPrefs(); previewLookRefresh?.invoke(); stripRefresh() }
        dialog.show()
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
                    val streamRow = LinearLayout(this@PublicLiveActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(7), dp(12), dp(7))
                        background = rounded(0x553B3028, 14)
                        setOnClickListener {
                            streamTitle = title.ifBlank { streamTitle }
                            joinStream(id, name)
                        }
                    }
                    streamRow.addView(
                        profileAvatar(name, item.optString("avatar_url"), 44, GOLD, 2),
                        LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(10) }
                    )
                    val streamInfo = LinearLayout(this@PublicLiveActivity).apply { orientation = LinearLayout.VERTICAL }
                    streamInfo.addView(label(name, 14f).apply { typeface = Typeface.DEFAULT_BOLD; maxLines = 1 })
                    streamInfo.addView(label(title.ifBlank { "بث مباشر" }, 12f, Color.LTGRAY).apply { maxLines = 1 })
                    streamRow.addView(streamInfo, LinearLayout.LayoutParams(0, -2, 1f))
                    streamRow.addView(label("$count مشاهد", 12f, CYAN_SOFT).apply { typeface = Typeface.DEFAULT_BOLD })
                    list.addView(streamRow, LinearLayout.LayoutParams(-1, dp(62)).apply { bottomMargin = dp(7) })
                }
            } catch (e: Exception) {
                if (::list.isInitialized) list.addView(label(e.message ?: "تعذر تحميل البثوث", 13f, Color.LTGRAY))
            }
        }
    }

    private fun startHost() {
        streamTitle = streamTitle.ifBlank { "بث مباشر" }.take(120)
        scope.launch {
            try {
                val payload = JSONObject().put("title", streamTitle)
                    .put("category", streamCategory).put("is_announcement", announcement)
                val created = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams", payload, authToken)
                }
                if (created.status !in 200..299) throw Exception(created.body.optString("error", "تعذر إنشاء البث"))
                val stream = created.body.optJSONObject("stream")
                streamId = stream?.optString("id").orEmpty()
                hostName = stream?.optString("host_name").orEmpty().ifBlank { hostName }
                hostUserId = stream?.optString("host_user_id").orEmpty()
                hostPublicId = stream?.optString("host_public_id").orEmpty()
                    .ifBlank { stream?.optString("public_id").orEmpty() }
                hostAvatarUrl = stream?.optString("avatar_url").orEmpty()
                isHost = true
                val keepRenderer = renderer
                buildLiveScreen()
                keepRenderer?.let { v ->
                    (v.parent as? android.view.ViewGroup)?.removeView(v)
                    video.addView(v, FrameLayout.LayoutParams(-1, -1))
                }
                connect(created.body.optString("serverUrl"), created.body.optString("participantToken"), true)
            } catch (e: Exception) {
                val failedStreamId = streamId
                if (failedStreamId.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        try { AuthApi.post("/api/public-live/streams/$failedStreamId/end", JSONObject(), authToken) }
                        catch (_: Exception) { }
                    }
                    streamId = ""
                }
                notify(e.message ?: "فشل بدء البث")
            }
        }
    }

    // =====================================================================
    //                        LIVE SCREEN (host + viewer)
    // =====================================================================
    private fun buildLiveScreen() {
        root.removeAllViews()
        root.setPadding(0, 0, 0, 0)
        root.setBackgroundColor(Color.BLACK)
        entryQueue.clear(); bannerShowing = false; firstPollDone = false
        seenIds.clear(); lastLikes = -1; lastMessagesKey = ""
        regionRankChip = null; regionRankLabel = null
        likesProgressLabel = null; likesTrack = null; likesFill = null; supportersRow = null

        val stage = FrameLayout(this)
        root.addView(stage, LinearLayout.LayoutParams(-1, -1))

        video = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        stage.addView(video, FrameLayout.LayoutParams(-1, -1))
        pkVideoContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            elevation = dp(2).toFloat()
        }
        stage.addView(pkVideoContainer, FrameLayout.LayoutParams(0, 0))
        stage.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x88000000.toInt(), 0x00000000, 0x00000000, 0xCC000000.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))

        status = label("جارٍ الاتصال بالبث...", 14f).apply {
            gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)); background = pillBg(GLASS, 18)
        }
        stage.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        likesCountLabel = label("0", 15f).apply { typeface = Typeface.DEFAULT_BOLD }
        beansLabel = label("0", 12f, GOLD).apply { typeface = Typeface.DEFAULT_BOLD }

        // ---------- TOP ----------
        val topLayer = FrameLayout(this)
        stage.addView(topLayer, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val left = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        left.addView(iconButton(Ic.CLOSE, 40, 24) { onClosePressed() }, LinearLayout.LayoutParams(dp(40), dp(40)))
        viewerCountLabel = label("0", 13f).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            background = null
        }
        left.addView(viewerCountLabel, LinearLayout.LayoutParams(-2, dp(42)).apply { marginEnd = dp(8) })
        viewerCountLabel.setOnClickListener { showOnlineViewers() }
        // Viewer count stays as plain text without a glass frame or border.
        topViewers = LinearLayout(this)
        topLayer.addView(left, FrameLayout.LayoutParams(-2, dp(52), Gravity.LEFT or Gravity.TOP).apply { leftMargin = dp(10); topMargin = dp(6) })

        val right = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (!isHost) {
            val follow = iconButton(Ic.PLUS, 36, 20, CYAN) { comingSoon() /* TODO: follow API */ }
            right.addView(follow, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(8) })
        }
        val pill = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(3), dp(3), dp(3)); background = pillBg(GLASS, 28)
        }
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(label(hostName, 14f).apply {
            typeface = Typeface.DEFAULT_BOLD; isSingleLine = true; maxWidth = dp(120)
            ellipsize = TextUtils.TruncateAt.END
        })
        val shownHostId = hostPublicId.ifBlank { hostUserId }.ifBlank { "—" }
        info.addView(label("ID: $shownHostId", 10f, 0xFFE0E0E0.toInt()).apply {
            isSingleLine = true; maxWidth = dp(145); ellipsize = TextUtils.TruncateAt.END
        })
        pill.addView(info, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        pill.addView(
            profileAvatar(hostName, hostAvatarUrl, 42, if (isHost) 0 else GOLD, if (isHost) 0 else 2),
            LinearLayout.LayoutParams(dp(42), dp(42))
        )
        right.addView(pill, LinearLayout.LayoutParams(-2, dp(48)))
        topLayer.addView(right, FrameLayout.LayoutParams(-2, dp(52), Gravity.RIGHT or Gravity.TOP).apply { rightMargin = dp(10); topMargin = dp(6) })

        val row2 = FrameLayout(this)
        topLayer.addView(row2, FrameLayout.LayoutParams(-1, dp(40), Gravity.TOP).apply { topMargin = dp(62) })
        if (isHost) {
            val l2 = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            l2.addView(IconView(Ic.BACK, 0xFFE0E0E0.toInt()), LinearLayout.LayoutParams(dp(16), dp(16)))
            l2.addView(IconView(Ic.HOME), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(8) })
            l2.addView(View(this).apply { background = ovalBg(0xFF00E676.toInt()) }, LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginStart = dp(8) })
            row2.addView(l2, FrameLayout.LayoutParams(-2, -1, Gravity.LEFT).apply { leftMargin = dp(12) })
            val r2 = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(10), 0)
                background = pillBg(GLASS, 16)
                isClickable = true
                isFocusable = true
                contentDescription = "نقاط الترند"
                setOnClickListener { showPublicLiveTrending() }
            }
            trendPointsLabel = label("0", 13f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }
            r2.addView(trendPointsLabel)
            r2.addView(IconView(Ic.FLAME), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(4) })
            row2.addView(r2, FrameLayout.LayoutParams(-2, dp(30), Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(16) })
        } else {
            val titleChip = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), 0, dp(12), 0); background = pillBg(GLASS, 16)
            }
            titleChip.addView(IconView(Ic.BACK, 0xFFE0E0E0.toInt()), LinearLayout.LayoutParams(dp(14), dp(14)))
            titleChip.addView(label(streamTitle, 12f).apply {
                isSingleLine = true; maxWidth = dp(110); ellipsize = TextUtils.TruncateAt.MARQUEE
                marqueeRepeatLimit = -1; isSelected = true; setPadding(dp(4), 0, 0, 0)
            })
            row2.addView(titleChip, FrameLayout.LayoutParams(-2, dp(30), Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(10) })

            val chips = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val rankChip = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(8), 0); background = pillBg(GLASS, 16); visibility = View.GONE
            }
            regionRankLabel = label("1 st", 12f).apply { typeface = Typeface.DEFAULT_BOLD }
            rankChip.addView(regionRankLabel)
            rankChip.addView(IconView(Ic.CHEST), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(4) })
            regionRankChip = rankChip
            chips.addView(rankChip, LinearLayout.LayoutParams(-2, dp(30)).apply { marginEnd = dp(8) })
            val regionChip = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(8), 0); background = pillBg(GLASS, 16)
            }
            trendPointsLabel = label("0", 13f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }
            regionChip.addView(trendPointsLabel)
            regionChip.addView(IconView(Ic.FLAME), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(4) })
            regionChip.isClickable = true
            regionChip.setOnClickListener { showPublicLiveTrending() }
            rankChip.isClickable = true
            rankChip.setOnClickListener { showPublicLiveTrending() }
            chips.addView(regionChip, LinearLayout.LayoutParams(-2, dp(30)))
            row2.addView(chips, FrameLayout.LayoutParams(-2, -1, Gravity.RIGHT).apply { rightMargin = dp(10) })
        }

        // ---------- Likes board (viewer only) ----------
        if (!isHost) {
            stage.addView(buildLikesPanel(), FrameLayout.LayoutParams(dp(150), -2, Gravity.LEFT or Gravity.BOTTOM).apply {
                leftMargin = dp(8); bottomMargin = dp(330)
            })
        }

        // ---------- BOTTOM ----------
        val bottomLayer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        stage.addView(bottomLayer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        commentsList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(4), dp(10), dp(4)) }
        commentsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(36))
            addView(commentsList, FrameLayout.LayoutParams(-1, -2))
        }
        bottomLayer.addView(commentsScroll, LinearLayout.LayoutParams(-1, dp(165)))
        if (isHost) {
            commentsList.addView(TextView(this).apply {
                text = SYSTEM_NOTICE; textSize = 14f; setTextColor(Color.WHITE)
                textDirection = View.TEXT_DIRECTION_ANY_RTL; textAlignment = View.TEXT_ALIGNMENT_TEXT_START
                maxWidth = resources.displayMetrics.widthPixels - dp(60); setLineSpacing(0f, 1.2f)
            }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.RIGHT })
        }

        if (isHost) {
            val finder = FrameLayout(this)
            finder.addView(label("البحث عن ...", 13f).apply {
                typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(dp(20), 0, dp(20), 0)
                background = pillBg(CYAN, 18); setOnClickListener { comingSoon() }
            }, FrameLayout.LayoutParams(-2, dp(36), Gravity.LEFT).apply { leftMargin = dp(86) })
            bottomLayer.addView(finder, LinearLayout.LayoutParams(-1, dp(44)))

            val composer = commentPill().apply { visibility = View.GONE }
            composerRow = composer
            bottomLayer.addView(composer, LinearLayout.LayoutParams(-1, dp(46)).apply { leftMargin = dp(12); rightMargin = dp(12); bottomMargin = dp(6) })
        }

        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(6), dp(12), dp(12)) }
        if (isHost) {
            val barFrame = FrameLayout(this).apply { setPadding(dp(8), dp(6), dp(8), dp(12)) }
            val l = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            l.addView(iconButton(Ic.GIFT, 46, 32) { showPublicGiftPicker() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8) })
            l.addView(iconButton(Ic.CHEST, 46, 32) { comingSoon() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8) })
            l.addView(FrameLayout(this).apply {
                addView(TextView(this@PublicLiveActivity).apply {
                    text = "PK"; textSize = 24f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                    setTextColor(0xFFFFC107.toInt()); setShadowLayer(4f, 0f, 2f, 0xFF7A3E00.toInt()); gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
                setOnClickListener { onPKButton() }
            }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8) })
            l.addView(iconButton(Ic.LINK, 46, 30) { comingSoon() }, LinearLayout.LayoutParams(dp(46), dp(46)))
            barFrame.addView(l, FrameLayout.LayoutParams(-2, -2, Gravity.LEFT or Gravity.CENTER_VERTICAL))

            val rr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            rr.addView(iconButton(Ic.MENU, 46, 28) { showMenuSheet() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8) })
            rr.addView(FrameLayout(this).apply {
                addView(iconButton(Ic.WAND, 46, 28) { showBeautyStudio(0) }, FrameLayout.LayoutParams(dp(46), dp(46)))
                addView(View(this@PublicLiveActivity).apply { background = ovalBg(0xFFFF1744.toInt()) },
                    FrameLayout.LayoutParams(dp(10), dp(10), Gravity.TOP or Gravity.RIGHT).apply { topMargin = dp(4); rightMargin = dp(6) })
            }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8) })
            val chatBtn = iconButton(Ic.CHAT, 46, 28) { toggleComposer() }
            likeAnchor = chatBtn
            rr.addView(chatBtn, LinearLayout.LayoutParams(dp(46), dp(46)))
            barFrame.addView(rr, FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT or Gravity.CENTER_VERTICAL))
            bottomLayer.addView(barFrame, LinearLayout.LayoutParams(-1, -2))
        } else {
            val bg = GLASS
            val giftAction = iconButton(Ic.GIFT, 48, 30, bg) { showPublicGiftPicker() }
            bar.addView(giftAction, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
            val likeBtn = iconButton(Ic.LIPS, 48, 30, bg) { likeLive(); likeAnchor?.let { floatHeart(it) } }
            likeAnchor = likeBtn
            bar.addView(likeBtn, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
            val chestAction = iconButton(Ic.CHEST, 48, 30, bg) { comingSoon() }
            bar.addView(chestAction, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
            val menuAction = iconButton(Ic.MENU, 48, 26, bg) { showMenuSheet() }
            bar.addView(menuAction, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
            viewerComposerActions = listOf(giftAction, likeBtn, chestAction, menuAction)
            bar.addView(commentPill(), LinearLayout.LayoutParams(0, dp(48), 1f))
            bottomLayer.addView(bar, LinearLayout.LayoutParams(-1, -2))
        }

        // ---------- OVERLAY (entry banners, floating hearts) ----------
        overlay = FrameLayout(this)
        stage.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        video.setOnClickListener {
            if (composerExpanded) collapseLiveComposer(clearText = false) else hideKeyboard()
            if (!isHost) { likeLive(); likeAnchor?.let { floatHeart(it) } }
        }

        ViewCompat.setOnApplyWindowInsetsListener(stage) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            topLayer.setPadding(0, sys.top, 0, 0)
            bottomLayer.setPadding(0, 0, 0, maxOf(sys.bottom, ime.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(stage)
    }

    private fun commentPill(): LinearLayout {
        val pill = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), 0, dp(8), 0)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xCC2C2C2C.toInt(), 0xCC151515.toInt())).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), 0x9955DCCB.toInt())
            }
        }
        composerPrompt = label("قل شيئاً...", 13f, 0xDDFFFFFF.toInt()).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            setPadding(dp(12), 0, dp(12), 0)
            isClickable = true
            setOnClickListener { expandLiveComposer() }
        }
        pill.addView(composerPrompt, LinearLayout.LayoutParams(0, dp(44), 1f))
        commentInput = EditText(this).apply {
            hint = "اكتب تعليقاً..."; setHintTextColor(0x99FFFFFF.toInt()); setTextColor(Color.WHITE)
            textSize = 14f; isSingleLine = true; maxLines = 1; background = null
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            setPadding(dp(10), 0, dp(10), 0)
            textDirection = View.TEXT_DIRECTION_ANY_RTL; textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            imeOptions = EditorInfo.IME_ACTION_SEND
            visibility = View.GONE
            setOnEditorActionListener { _, actionId, event ->
                val enter = event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                    event.action == android.view.KeyEvent.ACTION_DOWN
                if (actionId == EditorInfo.IME_ACTION_SEND || enter) { sendLiveComment(); true } else false
            }
        }
        pill.addView(commentInput, LinearLayout.LayoutParams(0, dp(44), 1f))
        commentSendButton = label("إرسال", 12f, Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF00CFAE.toInt(), 0xFF22AEEB.toInt())).apply { cornerRadius = dp(20).toFloat() }
            visibility = View.GONE
            setOnClickListener { sendLiveComment() }
        }
        pill.addView(commentSendButton, LinearLayout.LayoutParams(-2, dp(38)).apply { marginStart = dp(5) })
        return pill
    }

    private fun expandLiveComposer() {
        if (composerExpanded) {
            commentInput.requestFocus()
            commentInput.post {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(commentInput, InputMethodManager.SHOW_IMPLICIT)
            }
            return
        }
        composerExpanded = true
        if (!isHost) viewerComposerActions.forEach { it.visibility = View.GONE }
        composerPrompt?.visibility = View.GONE
        commentInput.visibility = View.VISIBLE
        commentSendButton?.visibility = View.VISIBLE
        commentInput.requestFocus()
        commentInput.post {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(commentInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun collapseLiveComposer(clearText: Boolean = true) {
        composerExpanded = false
        if (clearText) commentInput.setText("")
        commentInput.clearFocus()
        commentInput.visibility = View.GONE
        composerPrompt?.visibility = View.VISIBLE
        commentSendButton?.visibility = View.GONE
        if (!isHost) viewerComposerActions.forEach { it.visibility = View.VISIBLE }
        hideKeyboard()
    }

    private fun buildLikesPanel(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(10)); background = pillBg(GLASS, 14)
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(iconButton(Ic.CHEVRON_UP, 22, 16, 0x33FFFFFF) {
            supportersRow?.let { it.visibility = if (it.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        header.addView(label("لوحة الإعجابات", 14f).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; isSingleLine = true
        }, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(header)

        likesProgressLabel = label("0/5000", 13f).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }
        panel.addView(likesProgressLabel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val track = FrameLayout(this).apply { background = pillBg(0x44FFFFFF, 3) }
        val fill = View(this).apply { background = pillBg(PINK, 3) }
        track.addView(fill, FrameLayout.LayoutParams(0, -1))
        likesTrack = track; likesFill = fill
        panel.addView(track, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(4) })

        supportersRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        panel.addView(supportersRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return panel
    }

    private fun updateLikesPanel(likes: Int) {
        val tiers = intArrayOf(1000, 5000, 10000, 50000, 100000, 500000)
        val target = tiers.firstOrNull { it > likes } ?: tiers.last()
        likesProgressLabel?.text = "$likes/$target"
        val track = likesTrack ?: return
        val fill = likesFill ?: return
        track.post {
            val w = (track.width * (likes.coerceAtMost(target).toFloat() / target)).toInt()
            fill.layoutParams = FrameLayout.LayoutParams(w, -1)
        }
    }

    private fun levelBadge(level: Int): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(dp(5), 0, dp(7), 0)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFFFFC107.toInt(), 0xFFFF9800.toInt()))
            .apply { cornerRadius = dp(10).toFloat() }
        addView(IconView(Ic.DIAMOND, 0xFF4DD0E1.toInt()), LinearLayout.LayoutParams(dp(12), dp(12)))
        addView(label("$level", 11f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(dp(2), 0, 0, 0) })
    }

    // ---------- comments ----------
    private fun commentRow(name: String, msg: String, type: String, fromHost: Boolean, level: Int): View {
        val maxW = resources.displayMetrics.widthPixels - dp(40)
        fun styled(parts: List<Triple<String, Int, Boolean>>) = SpannableStringBuilder().apply {
            for ((t, color, bold) in parts) {
                val start = length; append(t)
                setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (bold) setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        fun tv(text: CharSequence) = TextView(this).apply {
            this.text = text; textSize = 14f; setTextColor(Color.WHITE); maxWidth = maxW
            textDirection = View.TEXT_DIRECTION_ANY_RTL; textAlignment = View.TEXT_ALIGNMENT_TEXT_START
        }
        val nameColor = if (fromHost) GOLD else CYAN_SOFT
        return when (type) {
            "gift" -> tv(styled(listOf(Triple("$name ", GOLD, true), Triple(msg, GOLD, false))))
                .apply { setShadowLayer(3f, 0f, 1f, Color.BLACK) }
            "system" -> tv(msg).apply { setShadowLayer(3f, 0f, 1f, Color.BLACK) }
            "join" -> LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(5), dp(12), dp(5)); background = pillBg(GLASS, 16)
                addView(levelBadge(level), LinearLayout.LayoutParams(-2, dp(18)).apply { marginEnd = dp(6) })
                addView(tv(styled(listOf(Triple("$name ", nameColor, true), Triple(msg.ifBlank { "لقد انضمت" }, Color.WHITE, false)))))
            }
            else -> tv(styled(listOf(Triple("$name: ", nameColor, true), Triple(msg, Color.WHITE, false)))).apply {
                setPadding(dp(12), dp(6), dp(12), dp(6)); background = pillBg(GLASS, 16)
            }
        }
    }

    private fun renderMessages(arr: JSONArray?) {
        if (arr == null) return
        val key = "${arr.length()}:${arr.optJSONObject(arr.length() - 1)?.optString("id")}"
        if (key == lastMessagesKey) return
        lastMessagesKey = key
        val keepNotice = isHost && commentsList.childCount > 0
        val notice = if (keepNotice) commentsList.getChildAt(0) else null
        commentsList.removeAllViews()
        if (notice != null) commentsList.addView(notice)
        val counts = LinkedHashMap<String, Int>()
        val start = (arr.length() - 40).coerceAtLeast(0)
        for (i in start until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id", "$i")
            val name = item.optString("display_name", "مستخدم").take(24)
            val msg = item.optString("message", "").take(140)
            val type = item.optString("type", "chat")
            val level = item.optInt("level", 1)
            val fromHost = item.optBoolean("is_host", false)
            val isNew = seenIds.add(id)
            if (type == "join" && isNew && firstPollDone) enqueueEntry(name, level)
            if (type == "chat") counts[name] = (counts[name] ?: 0) + 1
            commentsList.addView(commentRow(name, msg, type, fromHost, level),
                LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.RIGHT; bottomMargin = dp(5) })
        }
        firstPollDone = true
        refreshTopViewers(lastTopViewers)
        refreshSupporters(counts)
        commentsScroll.post { commentsScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun rankColors() = intArrayOf(GOLD, 0xFFC0C8D4.toInt(), 0xFFCD7F32.toInt())

    private fun showOnlineViewers() {
        val viewers = lastTopViewers
        if (viewers.length() == 0) {
            AlertDialog.Builder(this).setTitle("المشاهدون الآن")
                .setMessage("لا توجد أسماء متاحة حالياً، يتم تحديث العدد تلقائياً.")
                .setPositiveButton("حسناً", null).show()
            return
        }
        val rows = ArrayList<String>()
        for (i in 0 until viewers.length()) {
            val item = viewers.optJSONObject(i) ?: continue
            val name = item.optString("display_name").ifBlank { "مستخدم" }
            rows.add("${i + 1}. $name")
        }
        AlertDialog.Builder(this).setTitle("المشاهدون الآن • ${viewerCountLabel.text}")
            .setItems(rows.toTypedArray(), null)
            .setPositiveButton("إغلاق", null).show()
    }

    private fun showPublicLiveTrending() {
        if (leaving || isFinishing) return
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    AuthApi.get("/api/public-live/trending", authToken)
                }
                if (response.status !in 200..299) {
                    Toast.makeText(this@PublicLiveActivity, "تعذر تحميل ترند البثوث", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val streams = response.body.optJSONArray("streams") ?: JSONArray()
                if (streams.length() == 0) {
                    AlertDialog.Builder(this@PublicLiveActivity)
                        .setTitle("ترند البثوث")
                        .setMessage("لا توجد بثوث نشطة في الترند حالياً")
                        .setPositiveButton("حسناً", null).show()
                    return@launch
                }
                val dialog = Dialog(this@PublicLiveActivity)
                val density = resources.displayMetrics.density
                fun px(v: Int) = (v * density).toInt()
                val ink = Color.rgb(30, 32, 38)
                val muted = Color.rgb(140, 144, 152)
                fun tv(value: String, size: Float, color: Int, bold: Boolean = false) =
                    TextView(this@PublicLiveActivity).apply {
                        text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
                        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
                    }
                fun compact(value: Long) = if (value >= 1000L) String.format(java.util.Locale.US, "%.1fk", value / 1000.0) else value.toString()
                fun avatar(item: JSONObject, size: Int): View {
                    val name = item.optString("host_name").ifBlank { "مستخدم" }
                    val image = profileAvatar(name, item.optString("avatar_url"), size, GOLD, 2)
                    return image
                }
                fun openStream(item: JSONObject) {
                    val selected = item.optString("id")
                    dialog.dismiss()
                    if (selected.isNotBlank() && selected != streamId) {
                        streamTitle = item.optString("title").ifBlank { "بث مباشر" }
                        joinStream(selected, item.optString("host_name").ifBlank { "مستخدم" })
                    }
                }
                val root = LinearLayout(this@PublicLiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    background = GradientDrawable().apply {
                        setColor(Color.WHITE)
                        val radius = px(24).toFloat()
                        cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
                    }
                }
                val header = FrameLayout(this@PublicLiveActivity)
                header.addView(tv("ترند البثوث المباشرة", 17f, ink, true), FrameLayout.LayoutParams(-1, px(54), Gravity.CENTER))
                header.addView(iconButton(Ic.CLOSE, 38, 20, Color.TRANSPARENT) { dialog.dismiss() },
                    FrameLayout.LayoutParams(px(38), px(38), Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = px(10) })
                root.addView(header, LinearLayout.LayoutParams(-1, px(58)))
                root.addView(View(this@PublicLiveActivity).apply {
                    background = GradientDrawable().apply { cornerRadius = px(2).toFloat(); setColor(CYAN) }
                }, LinearLayout.LayoutParams(px(24), px(3)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = px(10) })
                val scroll = ScrollView(this@PublicLiveActivity).apply { overScrollMode = View.OVER_SCROLL_NEVER }
                val content = LinearLayout(this@PublicLiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(px(14), px(6), px(14), px(10))
                }
                val podium = LinearLayout(this@PublicLiveActivity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                val slots = listOf(1, 0, 2)
                val colors = listOf(0xFFE4EAF5.toInt(), 0xFFFFE8A3.toInt(), 0xFFF4D8CB.toInt())
                for ((slot, index) in slots.withIndex()) {
                    val item = streams.optJSONObject(index)
                    val card = LinearLayout(this@PublicLiveActivity).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(px(4), px(12), px(4), px(10))
                        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                            intArrayOf(colors[index], 0xFFF9FAFC.toInt())).apply { cornerRadius = px(16).toFloat() }
                        isClickable = item != null
                        if (item != null) setOnClickListener { openStream(item) }
                    }
                    if (item != null) {
                        card.addView(tv((index + 1).toString(), 14f, Color.WHITE, true).apply {
                            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(colors[index]) }
                        }, LinearLayout.LayoutParams(px(28), px(28)).apply { bottomMargin = px(7) })
                        card.addView(avatar(item, if (index == 0) 76 else 64),
                            LinearLayout.LayoutParams(px(if (index == 0) 76 else 64), px(if (index == 0) 76 else 64)))
                        card.addView(tv(item.optString("host_name").ifBlank { "مستخدم" }, 12f, ink, true).apply {
                            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                        }, LinearLayout.LayoutParams(-1, px(28)))
                        card.addView(tv("🔥 " + compact(item.optLong("trend_points")), 12f, ink, true),
                            LinearLayout.LayoutParams(-1, px(22)))
                    } else card.addView(tv("—", 20f, muted), LinearLayout.LayoutParams(-1, px(70)))
                    podium.addView(card, LinearLayout.LayoutParams(0, px(if (index == 0) 220 else 190), if (index == 0) 1.1f else 1f).apply {
                        if (slot > 0) marginStart = px(7)
                    })
                }
                content.addView(podium, LinearLayout.LayoutParams(-1, px(220)).apply { bottomMargin = px(8) })
                for (index in 3 until streams.length()) {
                    val item = streams.optJSONObject(index) ?: continue
                    val row = LinearLayout(this@PublicLiveActivity).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        layoutDirection = View.LAYOUT_DIRECTION_RTL
                        setPadding(px(6), px(6), px(6), px(6))
                        background = GradientDrawable().apply { cornerRadius = px(13).toFloat(); setColor(Color.WHITE) }
                        isClickable = true; setOnClickListener { openStream(item) }
                    }
                    row.addView(tv((index + 1).toString(), 14f, muted, true), LinearLayout.LayoutParams(px(38), px(50)))
                    row.addView(avatar(item, 46), LinearLayout.LayoutParams(px(46), px(46)))
                    val info = LinearLayout(this@PublicLiveActivity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
                    info.addView(tv(item.optString("host_name").ifBlank { "مستخدم" }, 14f, ink, true).apply { gravity = Gravity.RIGHT; maxLines = 1 })
                    info.addView(tv(item.optString("title").ifBlank { "بث مباشر" }, 11f, muted).apply { gravity = Gravity.RIGHT; maxLines = 1 })
                    row.addView(info, LinearLayout.LayoutParams(0, px(50), 1f).apply { marginStart = px(8); marginEnd = px(8) })
                    row.addView(tv("🔥 " + compact(item.optLong("trend_points")), 12f, ink, true), LinearLayout.LayoutParams(-2, px(50)))
                    content.addView(row, LinearLayout.LayoutParams(-1, px(62)).apply { bottomMargin = px(5) })
                }
                scroll.addView(content)
                root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
                dialog.setContentView(root)
                dialog.setCanceledOnTouchOutside(true)
                dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                dialog.window?.setDimAmount(0.45f)
                dialog.show()
                dialog.window?.setLayout(-1, (resources.displayMetrics.heightPixels * 0.80f).toInt())
                dialog.window?.setGravity(Gravity.BOTTOM)
            } catch (error: Exception) {
                android.util.Log.e("BAK_PUBLIC_TREND", "Could not load public live trend", error)
                Toast.makeText(this@PublicLiveActivity, "تعذر تحميل الترند، حاول مرة أخرى", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showTrendStatus() {
        val rank = regionRankLabel?.text?.toString().orEmpty().ifBlank { "—" }
        val points = beansLabel.text?.toString().orEmpty().ifBlank { "0" }
        AlertDialog.Builder(this).setTitle("ترند البث العام")
            .setMessage("ترتيب البث: $rank\nنقاط الترند اليوم: $points")
            .setPositiveButton("حسناً", null).show()
    }

    private fun refreshTopViewers(viewers: JSONArray) {
        // Keep the header clean: viewer identities are shown only in the
        // list opened by tapping the transparent viewer-count square.
        topViewers.removeAllViews()
    }

    private fun refreshSupporters(counts: Map<String, Int>) {
        val row = supportersRow ?: return
        row.removeAllViews()
        counts.entries.sortedByDescending { it.value }.take(3).forEachIndexed { idx, e ->
            val ring = rankColors()[idx]
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            val cell = FrameLayout(this)
            cell.addView(avatar(e.key, 38, ring, 2), FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
            cell.addView(label("${idx + 1}", 9f, Color.BLACK).apply {
                typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; background = ovalBg(ring)
            }, FrameLayout.LayoutParams(dp(14), dp(14), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            col.addView(cell, LinearLayout.LayoutParams(dp(42), dp(44)))
            col.addView(label(e.key, 10f).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER })
            row.addView(col, LinearLayout.LayoutParams(dp(46), -2))
        }
    }

    // ---------- entry banner ("xxx is coming!") ----------
    private fun enqueueEntry(name: String, level: Int) { entryQueue.add(name to level); pumpEntries() }

    private fun pumpEntries() {
        if (bannerShowing) return
        val layer = overlay ?: return
        val (name, level) = entryQueue.removeFirstOrNull() ?: return
        bannerShowing = true
        val banner = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(8), dp(30), dp(8))
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xE64A3217.toInt(), 0xCC2A1B0B.toInt(), 0x33000000)).apply {
                cornerRadius = dp(32).toFloat(); setStroke(dp(1), 0x88FFD36B.toInt())
            }
        }
        banner.addView(label("Lv$level", 26f, 0x66FFE082).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC); setPadding(0, 0, dp(16), 0)
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val line1 = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        line1.addView(levelBadge(level), LinearLayout.LayoutParams(-2, dp(18)).apply { marginEnd = dp(6) })
        line1.addView(label(name, 17f, GOLD).apply {
            typeface = Typeface.DEFAULT_BOLD; isSingleLine = true; maxWidth = dp(160); ellipsize = TextUtils.TruncateAt.END
        })
        col.addView(line1)
        col.addView(label(ENTRY_SUFFIX, 18f).apply { setPadding(0, dp(2), 0, 0) })
        banner.addView(col)
        layer.addView(banner, FrameLayout.LayoutParams(-2, dp(62), Gravity.LEFT or Gravity.TOP).apply { topMargin = dp(215) })
        banner.translationX = resources.displayMetrics.widthPixels.toFloat()
        banner.animate().translationX(0f).setDuration(450).setInterpolator(DecelerateInterpolator()).withEndAction {
            banner.postDelayed({
                banner.animate().alpha(0f).translationX(-dp(60).toFloat()).setDuration(350).withEndAction {
                    layer.removeView(banner); bannerShowing = false; pumpEntries()
                }.start()
            }, 2200)
        }.start()
    }

    // ---------- floating hearts ----------
    private fun floatHeart(from: View) {
        val layer = overlay ?: return
        val size = dp(34)
        val colors = listOf(PINK, 0xFFFF6B6B.toInt(), GOLD, 0xFF7C4DFF.toInt(), CYAN)
        val heart = IconView(Ic.HEART, colors.random())
        val a = IntArray(2); from.getLocationInWindow(a)
        val b = IntArray(2); layer.getLocationInWindow(b)
        layer.addView(heart, FrameLayout.LayoutParams(size, size, Gravity.LEFT or Gravity.TOP).apply {
            leftMargin = a[0] - b[0] + (from.width - size) / 2; topMargin = a[1] - b[1]
        })
        heart.animate().translationY(-dp(280).toFloat()).translationX((-dp(40)..dp(40)).random().toFloat())
            .alpha(0f).scaleX(1.4f).scaleY(1.4f).setDuration(1500).setInterpolator(DecelerateInterpolator())
            .withEndAction { layer.removeView(heart) }.start()
    }

    // ---------- actions ----------
    private fun onClosePressed() {
        if (isHost) {
            AlertDialog.Builder(this).setMessage("هل تريد إنهاء البث؟")
                .setPositiveButton("إنهاء") { _, _ -> leaveAndFinish() }
                .setNegativeButton("إلغاء", null).show()
        } else leaveAndFinish()
    }

    private fun toggleMic() {
        scope.launch {
            try {
                micMuted = !micMuted
                room?.localParticipant?.setMicrophoneEnabled(!micMuted)
            } catch (_: Exception) {
                micMuted = !micMuted
                Toast.makeText(this@PublicLiveActivity, "تعذر تغيير المايك", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleCamera() {
        scope.launch {
            try {
                cameraDisabled = !cameraDisabled
                room?.localParticipant?.setCameraEnabled(!cameraDisabled)
            } catch (_: Exception) {
                cameraDisabled = !cameraDisabled
                Toast.makeText(this@PublicLiveActivity, "تعذر تغيير الكاميرا", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleComposer() {
        val row = composerRow ?: return
        if (row.visibility == View.VISIBLE) { hideComposer(); return }
        row.visibility = View.VISIBLE
        expandLiveComposer()
    }

    private fun hideComposer() {
        composerRow?.visibility = View.GONE
        collapseLiveComposer()
    }

    private fun hideKeyboard() {
        if (!::commentInput.isInitialized) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(commentInput.windowToken, 0)
    }

    private fun reportPublicLive() {
        if (streamId.isBlank() || hostUserId.isBlank()) {
            Toast.makeText(this, "تعذر تحديد صاحب البث", Toast.LENGTH_SHORT).show()
            return
        }
        val reasons = arrayOf("مضايقة أو تحرش", "محتوى غير لائق", "عنف", "احتيال أو إزعاج", "سلامة الأطفال: استغلال أو تعريض قاصر للخطر", "سبب آخر")
        val keys = arrayOf("harassment", "nudity", "violence", "spam", "underage", "other")
        AlertDialog.Builder(this).setTitle("الإبلاغ عن البث")
            .setItems(reasons) { _, which ->
                scope.launch {
                    try {
                        val response = withContext(Dispatchers.IO) {
                            AuthApi.post("/api/public-live/streams/$streamId/report",
                                JSONObject().put("reported_user_id", hostUserId)
                                    .put("reason", keys[which]), authToken)
                        }
                        Toast.makeText(this@PublicLiveActivity,
                            if (response.status in 200..299) "تم إرسال البلاغ للمراجعة"
                            else response.body.optString("error", "تعذر إرسال البلاغ"),
                            Toast.LENGTH_LONG).show()
                    } catch (_: Exception) {
                        Toast.makeText(this@PublicLiveActivity, "تعذر الاتصال لإرسال البلاغ", Toast.LENGTH_SHORT).show()
                    }
                }
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun moderatePublicViewer(viewer: JSONObject) {
        val userId = viewer.optString("user_id")
        val name = viewer.optString("display_name").ifBlank { "مستخدم" }
        if (userId.isBlank() || userId == "null") return
        val actions = arrayOf("كتم 5 دقائق", "حظر من البث", "إلغاء الكتم", "إلغاء الحظر")
        val keys = arrayOf("mute", "ban", "unmute", "unban")
        AlertDialog.Builder(this).setTitle("إدارة $name")
            .setItems(actions) { _, which ->
                scope.launch {
                    try {
                        val payload = JSONObject().put("user_id", userId).put("action", keys[which])
                        if (which == 0) payload.put("duration_seconds", 300)
                        val response = withContext(Dispatchers.IO) {
                            AuthApi.post("/api/public-live/streams/$streamId/moderation", payload, authToken)
                        }
                        Toast.makeText(this@PublicLiveActivity,
                            if (response.status in 200..299) "تم تنفيذ الإجراء"
                            else response.body.optString("error", "تعذر تنفيذ الإجراء"),
                            Toast.LENGTH_LONG).show()
                    } catch (_: Exception) {
                        Toast.makeText(this@PublicLiveActivity, "تعذر الاتصال بالإدارة", Toast.LENGTH_SHORT).show()
                    }
                }
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun showPublicModerationTargets() {
        val viewers = lastTopViewers
        if (viewers.length() == 0) {
            Toast.makeText(this, "لا توجد أسماء مشاهدين متاحة حالياً", Toast.LENGTH_SHORT).show()
            return
        }
        val entries = ArrayList<JSONObject>()
        val names = ArrayList<String>()
        for (i in 0 until viewers.length()) {
            val item = viewers.optJSONObject(i) ?: continue
            if (item.optString("user_id").isBlank()) continue
            entries.add(item)
            names.add(item.optString("display_name").ifBlank { "مستخدم" })
        }
        if (entries.isEmpty()) return
        AlertDialog.Builder(this).setTitle("اختر مشاهداً لإدارته")
            .setItems(names.toTypedArray()) { _, which -> moderatePublicViewer(entries[which]) }
            .setNegativeButton("إغلاق", null).show()
    }

    private fun showMenuSheet() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val r = dp(22).toFloat()
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(24))
            background = GradientDrawable().apply { setColor(0xF2161616.toInt()); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        }
        fun row(text: String, color: Int = Color.WHITE, action: () -> Unit) {
            sheet.addView(label(text, 16f, color).apply {
                gravity = Gravity.CENTER; setOnClickListener { dialog.dismiss(); action() }
            }, LinearLayout.LayoutParams(-1, dp(52)))
        }
        if (isHost) {
            row(if (micMuted) "تشغيل المايك" else "إيقاف المايك") { toggleMic() }
            row(if (cameraDisabled) "تشغيل الكاميرا" else "إيقاف الكاميرا") { toggleCamera() }
            row("✨  التجميل والفلاتر") { showBeautyStudio(0) }
            row("🔄  قلب الكاميرا") { flipCamera() }
            row("إدارة المشاهدين") { showPublicModerationTargets() }
            row("إنهاء البث", 0xFFFF5252.toInt()) { onClosePressed() }
        } else {
            row("مشاركة") { comingSoon() }
            row("إبلاغ", 0xFFFF5252.toInt()) { reportPublicLive() }
            row("مغادرة البث") { leaveAndFinish() }
        }
        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.BOTTOM)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }


    // ================= Networking / LiveKit =================
    private fun joinStream(id: String, name: String = "") {
        scope.launch {
            try {
                val joined = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams/$id/join", JSONObject(), authToken)
                }
                if (joined.status !in 200..299) throw Exception(joined.body.optString("error", "تعذر دخول البث"))
                streamId = id
                // The server is authoritative: the owner may reopen their own live card.
                isHost = joined.body.optString("role") == "host"
                val stream = joined.body.optJSONObject("stream")
                hostName = name.ifBlank { stream?.optString("host_name").orEmpty() }.ifBlank { "مستخدم" }
                hostUserId = stream?.optString("host_user_id").orEmpty()
                hostPublicId = stream?.optString("host_public_id").orEmpty()
                    .ifBlank { stream?.optString("public_id").orEmpty() }
                hostAvatarUrl = stream?.optString("avatar_url").orEmpty()
                buildLiveScreen()
                connect(joined.body.optString("serverUrl"), joined.body.optString("participantToken"), isHost)
            } catch (e: Exception) {
                try {
                    withContext(Dispatchers.IO) {
                        val action = if (isHost) "end" else "leave"
                        AuthApi.post("/api/public-live/streams/$id/$action", JSONObject(), authToken)
                    }
                } catch (_: Exception) { }
                notify(e.message ?: "تعذر دخول البث")
            }
        }
    }

    private suspend fun connect(serverUrl: String, token: String, host: Boolean) {
        isHost = host
        val liveRoom = ensureRoom()
        liveRoom.connect(serverUrl, token)
        connected = true
        if (host) {
            liveRoom.localParticipant.setMicrophoneEnabled(true)
            // The custom camera track already exists when the host came from the preview screen;
            // otherwise it is created here. Never create a second default camera.
            val cameraTrack = ensureHostPipeline()
            val published = liveRoom.localParticipant.publishVideoTrack(cameraTrack)
            if (!published) {
                cameraTrack.stopCapture()
                cameraTrack.stop()
                cameraTrack.dispose()
                hostCameraTrack = null
                beautyProcessor?.dispose()
                beautyProcessor = null
                throw IllegalStateException("تعذر نشر كاميرا البث")
            }
            if (rendererTrack !== cameraTrack) showVideo(cameraTrack, true)
        }
        status.visibility = View.GONE
        startLivePolling()
        startPublicGiftWatch()
        startPKPolling()
    }

    private fun onLikesChanged(likes: Int) {
        likesCountLabel.text = "$likes"
        updateLikesPanel(likes)
        if (isHost && lastLikes >= 0 && likes > lastLikes) {
            val anchor = likeAnchor
            if (anchor != null) repeat(minOf(likes - lastLikes, 5)) { i -> anchor.postDelayed({ floatHeart(anchor) }, i * 150L) }
        }
        lastLikes = likes
    }

    private fun ordinal(n: Int) = when {
        n % 100 in 11..13 -> "$n th"
        n % 10 == 1 -> "$n st"
        n % 10 == 2 -> "$n nd"
        n % 10 == 3 -> "$n rd"
        else -> "$n th"
    }

    // =====================================================================
    //                     PK CHALLENGE  (v2 - professional)
    //  invite -> accept -> 3..2..1 -> 5:00 split screen + score bar -> result
    // =====================================================================
    private val PK_INVITE_TIMEOUT_MS = 30_000L
    private val PK_DURATION_SECONDS = 300          // 5 minutes
    private var pkHud: PKHud? = null
    private var pkClockOffsetMs = 0L               // server clock - device clock
    private var pkDismissedFor = ""                // match id whose result/notice was already closed
    private var pkLastMatch: JSONObject? = null
    private var pkAudioTrack: io.livekit.android.room.track.RemoteAudioTrack? = null
    private var pkOpponentMuted = false
    private var pkTickJob: Job? = null

    private fun pkNow() = System.currentTimeMillis() + pkClockOffsetMs
    private fun pkTopPx() = maxOf((resources.displayMetrics.heightPixels * 0.175f).toInt(), dp(150))
    private fun pkHeightPx() = (resources.displayMetrics.heightPixels * 0.375f).toInt()
    private fun pkClean(v: String?): String? = v?.takeIf { it.isNotBlank() && it != "null" }

    // ---------------------------------------------------------------- polling
    private fun startPKPolling() {
        pkPollingJob?.cancel()
        pkTickJob?.cancel()
        pkPollingJob = scope.launch {
            while (isActive && connected && streamId.isNotBlank() && !leaving) {
                try {
                    val response = withContext(Dispatchers.IO) {
                        AuthApi.get("/api/public-live/pk/current?stream_id=$streamId", authToken)
                    }
                    if (response.status in 200..299) {
                        val serverNow = response.body.optLong("server_now_ms", 0L)
                        if (serverNow > 0) pkClockOffsetMs = serverNow - System.currentTimeMillis()
                        val match = response.body.optJSONObject("match")
                        if (match == null) pkTeardown() else handlePKMatch(match)
                    }
                } catch (_: CancellationException) { return@launch }
                catch (_: Exception) { }
                delay(if (pkMatchId.isNotBlank()) 1000L else 2000L)
            }
        }
        // Local ticker: smooth countdown / timer without waiting for the network.
        pkTickJob = scope.launch {
            while (isActive) {
                try { pkHud?.tick() } catch (_: Exception) { }
                delay(250)
            }
        }
    }

    private suspend fun handlePKMatch(summary: JSONObject) {
        val id = summary.optString("id")
        val status = summary.optString("status")
        val terminal = status in listOf("completed", "rejected", "expired", "cancelled")
        if (terminal && pkDismissedFor == id) { pkTeardown(); return }

        var match = summary
        if (status == "countdown" || status == "active" || status == "completed") {
            val detail = withContext(Dispatchers.IO) {
                AuthApi.get("/api/public-live/pk/$id?stream_id=$streamId", authToken)
            }
            if (detail.status in 200..299) match = detail.body.optJSONObject("match") ?: summary
        }
        pkMatchId = id
        pkLastMatch = match

        // Pre-connect the opponent camera during the 3-2-1 so the video is ready at 00.
        if (status == "countdown" || status == "active" || status == "completed") connectPKOpponent(match)
        else disconnectPKOpponent()

        applyPKSplitLayout(status == "active" || status == "completed")
        renderPKPanel(match)
    }

    private fun pkTeardown() {
        pkMatchId = ""
        pkLastMatch = null
        removePKPanel()
        disconnectPKOpponent()
    }

    fun pkDismiss(matchId: String) {
        pkDismissedFor = matchId
        pkTeardown()
    }

    // ---------------------------------------------------- opponent video room
    private fun connectPKOpponent(match: JSONObject) {
        val matchId = match.optString("id")
        if (matchId.isBlank() || matchId == "null" || pkConnectedMatchId == matchId) return
        if (pkRoom != null) disconnectPKOpponent()
        pkConnectedMatchId = matchId
        scope.launch {
            try {
                val credentials = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/pk/$matchId/join", JSONObject(), authToken)
                }
                if (credentials.status !in 200..299) throw Exception(credentials.body.optString("error", "تعذر الاتصال بكاميرا المنافس"))
                val isOnA = streamId == match.optString("stream_a_id")
                val opponentToken = credentials.body.optString(if (isOnA) "token_b" else "token_a")
                val server = credentials.body.optString("serverUrl")
                if (opponentToken.isBlank() || server.isBlank()) throw Exception("بيانات كاميرا المنافس غير مكتملة")
                val egl = liveVideoEglBase ?: EglBase.create().also { liveVideoEglBase = it }
                val other = LiveKit.create(applicationContext, overrides = LiveKitOverrides(eglBase = egl))
                pkRoom = other
                scope.launch {
                    other.events.collect { event ->
                        when (event) {
                            is RoomEvent.TrackSubscribed -> {
                                val t = event.track
                                if (t is VideoTrack && event.publication.source == Track.Source.CAMERA) runOnUiThread { showPKVideo(t) }
                                if (t is io.livekit.android.room.track.RemoteAudioTrack) {
                                    pkAudioTrack = t
                                    try { t.setVolume(if (pkOpponentMuted) 0.0 else 1.0) } catch (_: Exception) { }
                                }
                            }
                            is RoomEvent.TrackUnsubscribed -> {
                                if (event.track === pkRendererTrack) runOnUiThread { clearPKVideo() }
                                if (event.track === pkAudioTrack) pkAudioTrack = null
                            }
                            // Lost connection -> let the poller reconnect on its next tick.
                            is RoomEvent.Disconnected -> if (pkRoom === other) pkConnectedMatchId = ""
                            else -> Unit
                        }
                    }
                }
                other.connect(server, opponentToken)
                other.localParticipant.setMicrophoneEnabled(false)
                other.localParticipant.setCameraEnabled(false)
            } catch (e: Exception) {
                disconnectPKOpponent()
                Toast.makeText(this@PublicLiveActivity, e.message ?: "تعذر عرض كاميرا المنافس", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showPKVideo(track: VideoTrack) {
        val container = pkVideoContainer ?: return
        clearPKVideo()
        val view = TextureViewRenderer(this)
        (pkRoom ?: return).initVideoRenderer(view)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        view.setMirror(false)
        track.addRenderer(view)
        pkRenderer = view
        pkRendererTrack = track
        container.findViewWithTag<View>("pk_ph")?.let { container.removeView(it) }
        container.addView(view, 0, FrameLayout.LayoutParams(-1, -1))
    }

    private fun clearPKVideo() {
        val view = pkRenderer ?: return
        try { pkRendererTrack?.removeRenderer(view) } catch (_: Exception) {}
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        try { view.release() } catch (_: Exception) {}
        pkRenderer = null
        pkRendererTrack = null
    }

    /** Left half = my stream, right half = opponent, same geometry as the reference design. */
    private fun applyPKSplitLayout(enabled: Boolean) {
        val container = pkVideoContainer ?: return
        if (!enabled) {
            video.layoutParams = FrameLayout.LayoutParams(-1, -1)
            container.layoutParams = FrameLayout.LayoutParams(0, 0)
            container.visibility = View.GONE
            renderer?.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
            video.requestLayout(); container.requestLayout()
            return
        }
        val half = resources.displayMetrics.widthPixels / 2
        val top = pkTopPx()
        val h = pkHeightPx()
        video.layoutParams = FrameLayout.LayoutParams(half, h, Gravity.TOP or Gravity.LEFT).apply { topMargin = top }
        container.layoutParams = FrameLayout.LayoutParams(half, h, Gravity.TOP or Gravity.RIGHT).apply { topMargin = top }
        container.visibility = View.VISIBLE
        renderer?.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        if (pkRenderer == null && container.findViewWithTag<View>("pk_ph") == null) {
            container.addView(label("جارٍ الاتصال بالمنافس...", 12f, Color.LTGRAY).apply {
                tag = "pk_ph"; gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(-1, -1))
        }
        video.requestLayout(); container.requestLayout()
    }

    private fun disconnectPKOpponent() {
        pkConnectedMatchId = ""
        pkAudioTrack = null
        clearPKVideo()
        pkVideoContainer?.findViewWithTag<View>("pk_ph")?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        try { pkRoom?.disconnect() } catch (_: Exception) {}
        pkRoom = null
        applyPKSplitLayout(false)
    }

    private fun togglePKMute() {
        pkOpponentMuted = !pkOpponentMuted
        try { pkAudioTrack?.setVolume(if (pkOpponentMuted) 0.0 else 1.0) } catch (_: Exception) { }
        pkHud?.refreshMuteIcon()
    }

    // ---------------------------------------------------------------- HUD
    private fun removePKPanel() {
        pkHud?.let { hud -> (hud.root.parent as? android.view.ViewGroup)?.removeView(hud.root) }
        pkHud = null
    }

    private fun renderPKPanel(match: JSONObject) {
        val layer = overlay ?: return
        if (isFinishing || isDestroyed) return
        val id = match.optString("id")
        var hud = pkHud
        if (hud == null || hud.matchId != id) {
            removePKPanel()
            hud = PKHud(id)
            layer.addView(hud.root, FrameLayout.LayoutParams(-1, -1))
            pkHud = hud
        }
        hud.update(match)
    }

    private inner class PKHud(val matchId: String) {
        private val ctx: Context = this@PublicLiveActivity
        val root = FrameLayout(ctx).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }

        // views shown while the match is active
        private val barGroup = FrameLayout(ctx)
        private val bar = PKBarView(ctx)
        private val timerPill = LinearLayout(ctx)
        private val timerText = TextView(ctx)
        private val nameMine = TextView(ctx)
        private val nameOpp = TextView(ctx)
        private val muteBtn = TextView(ctx)
        private val floatLayer = FrameLayout(ctx)

        // phase layers
        private val inviteCard = LinearLayout(ctx)
        private val countdownLayer = FrameLayout(ctx)
        private val countNumber = TextView(ctx)
        private val resultCard = LinearLayout(ctx)

        private var status = ""
        private var startMs = 0L
        private var endMs = 0L
        private var expiresMs = 0L
        private var pendingSeenAt = 0L
        private var terminalAt = 0L
        private var lastMine = -1L
        private var lastOpp = -1L
        private var lastCount = -1
        private var lastSecPulse = -1
        private var inviteKey = ""
        private var countdownBuilt = false
        private var resultBuilt = false
        private var mineName = ""
        private var oppName = ""
        private var inviteProgress: View? = null
        private var inviteSecs: TextView? = null

        init {
            val top = pkTopPx()
            val h = pkHeightPx()
            val half = resources.displayMetrics.widthPixels / 2

            // ---- score bar (above the videos) ----
            barGroup.addView(bar, FrameLayout.LayoutParams(-1, -1))
            root.addView(barGroup, FrameLayout.LayoutParams(-1, dp(32), Gravity.TOP).apply { topMargin = top - dp(32) })
            barGroup.visibility = View.GONE

            // ---- timer pill "PK 04:59" ----
            timerPill.apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(3), dp(12), dp(3))
                background = pillBg(0xB3000000.toInt(), 14)
                addView(TextView(ctx).apply {
                    text = "PK"; textSize = 15f; setTextColor(GOLD)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
                timerText.apply {
                    text = "05:00"; textSize = 17f; setTextColor(Color.WHITE)
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                addView(timerText)
                visibility = View.GONE
            }
            root.addView(timerPill, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = top + dp(3) })

            // ---- names under each video ----
            fun nameChip(tv: TextView) = tv.apply {
                textSize = 12f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
                maxWidth = half - dp(64)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = pillBg(0x99000000.toInt(), 10)
                visibility = View.GONE
            }
            root.addView(nameChip(nameMine), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT).apply {
                topMargin = top + h - dp(32); leftMargin = dp(6)
            })
            root.addView(nameChip(nameOpp), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.RIGHT).apply {
                topMargin = top + h - dp(32); rightMargin = dp(6)
            })

            // ---- mute opponent audio ----
            muteBtn.apply {
                textSize = 14f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                background = ovalBg(0x99000000.toInt())
                visibility = View.GONE
                setOnClickListener { togglePKMute() }
            }
            root.addView(muteBtn, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or Gravity.LEFT).apply {
                topMargin = top + h - dp(36); leftMargin = half + dp(6)
            })
            refreshMuteIcon()

            root.addView(floatLayer, FrameLayout.LayoutParams(-1, -1))

            // ---- invite card ----
            inviteCard.apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = pillBg(0xF01A1025.toInt(), 20, 0x66FFC83D, 1)
                elevation = dp(14).toFloat(); visibility = View.GONE
            }
            root.addView(inviteCard, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
                leftMargin = dp(18); rightMargin = dp(18); topMargin = dp(150)
            })

            // ---- 3-2-1 splash ----
            countdownLayer.apply { setBackgroundColor(0xCC000000.toInt()); visibility = View.GONE; isClickable = true }
            root.addView(countdownLayer, FrameLayout.LayoutParams(-1, -1))

            // ---- result card ----
            resultCard.apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(26), dp(18), dp(26), dp(18))
                background = pillBg(0xE6140B1E.toInt(), 22, 0xAAFFC83D.toInt(), 2)
                elevation = dp(16).toFloat(); visibility = View.GONE
            }
            root.addView(resultCard, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = top + h / 2 - dp(60)
            })
        }

        fun refreshMuteIcon() { muteBtn.text = if (pkOpponentMuted) "🔇" else "🔊" }

        fun update(m: JSONObject) {
            val isA = streamId == m.optString("stream_a_id")
            fun f(k: String) = if (isA) k + "_a" else k + "_b"
            fun o(k: String) = if (isA) k + "_b" else k + "_a"
            mineName = pkClean(m.optString(f("name"))) ?: (if (isHost) "أنت" else "المتسابق الأول")
            oppName = pkClean(m.optString(o("name"))) ?: "المنافس"
            val mineScore = m.optLong(f("score")).coerceAtLeast(0L)
            val oppScore = m.optLong(o("score")).coerceAtLeast(0L)
            val oldStatus = status
            status = m.optString("status")
            startMs = m.optLong("starts_at_ms", 0L)
            endMs = m.optLong("ends_at_ms", 0L)
            expiresMs = m.optLong("expires_at_ms", 0L)
            if (status == "pending" && pendingSeenAt == 0L) pendingSeenAt = System.currentTimeMillis()
            val isTerminal = status in listOf("completed", "rejected", "expired", "cancelled")
            if (isTerminal && terminalAt == 0L) terminalAt = System.currentTimeMillis()

            // score bar + "+N" floaters
            bar.setScores(mineScore, oppScore)
            if (status == "active" && lastMine >= 0) {
                if (mineScore > lastMine) floatDelta(mineScore - lastMine, true)
                if (oppScore > lastOpp) floatDelta(oppScore - lastOpp, false)
            }
            lastMine = mineScore; lastOpp = oppScore
            nameMine.text = (if (mineScore > oppScore) "👑 " else "") + mineName
            nameOpp.text = (if (oppScore > mineScore) "👑 " else "") + oppName

            val showMatch = status == "active" || status == "completed"
            val vis = if (showMatch) View.VISIBLE else View.GONE
            barGroup.visibility = vis; timerPill.visibility = vis
            nameMine.visibility = vis; nameOpp.visibility = vis; muteBtn.visibility = vis
            countdownLayer.visibility = if (status == "countdown") View.VISIBLE else View.GONE
            inviteCard.visibility = if (status == "pending" || (isTerminal && status != "completed")) View.VISIBLE else View.GONE
            resultCard.visibility = if (status == "completed") View.VISIBLE else View.GONE

            when (status) {
                "pending", "rejected", "expired", "cancelled" -> buildInviteCard(m)
                "countdown" -> buildCountdown(m)
                "completed" -> buildResult(m, isA)
            }
            if (oldStatus != "active" && status == "active") {
                timerPill.scaleX = 0.7f; timerPill.scaleY = 0.7f
                timerPill.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(android.view.animation.OvershootInterpolator()).start()
            }
        }

        // ---- incoming / outgoing / terminal invite card
        private fun buildInviteCard(m: JSONObject) {
            val iAmInvitee = isHost && (streamId == m.optString("stream_b_id") ||
                (m.optString("stream_b_id").isBlank() && m.optString("host_b_id") == hostUserId))
            val key = "$status|$iAmInvitee"
            if (key == inviteKey) return
            inviteKey = key
            inviteCard.removeAllViews()
            inviteProgress = null; inviteSecs = null

            if (status == "pending" && !isHost) { inviteCard.visibility = View.GONE; return }

            val opponentAvatar = if (iAmInvitee) m.optString("avatar_a") else m.optString("avatar_b")
            val inviterName = if (iAmInvitee) pkClean(m.optString("name_a")) ?: "مضيف" else oppName
            val calleeName = if (iAmInvitee) mineName else pkClean(m.optString("name_b")) ?: "المنافس"
            if (status == "pending") {
                inviteCard.addView(profileAvatar(if (iAmInvitee) inviterName else calleeName, opponentAvatar.takeIf { it != "null" }.orEmpty(), 60, GOLD, 2),
                    LinearLayout.LayoutParams(dp(60), dp(60)))
                inviteCard.addView(label(
                    if (iAmInvitee) "$inviterName يدعوك لتحدّي PK" else "بانتظار قبول $calleeName",
                    16f, Color.WHITE).apply {
                    typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
                })
                inviteCard.addView(label("مدة التحدّي ${PK_DURATION_SECONDS / 60} دقائق", 12f, GOLD).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(8))
                })
                val track = FrameLayout(ctx).apply { background = pillBg(0x44FFFFFF, 4); layoutDirection = View.LAYOUT_DIRECTION_LTR }
                val fill = View(ctx).apply { background = pillBg(GOLD, 4); pivotX = 0f }
                track.addView(fill, FrameLayout.LayoutParams(-1, -1))
                inviteCard.addView(track, LinearLayout.LayoutParams(-1, dp(6)))
                inviteProgress = fill
                inviteSecs = label("30", 12f, Color.LTGRAY).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(8)) }
                inviteCard.addView(inviteSecs)

                val actions = LinearLayout(ctx).apply { gravity = Gravity.CENTER }
                if (iAmInvitee) {
                    actions.addView(actionButton("قبول") { answerPK(matchId, true) }.apply {
                        setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                        background = pillBg(0xFF00C853.toInt(), 22)
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
                    actions.addView(actionButton("رفض") { answerPK(matchId, false) }.apply {
                        setTextColor(Color.WHITE)
                        background = pillBg(0x66FFFFFF, 22)
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) })
                } else {
                    actions.addView(actionButton("إلغاء الدعوة") { cancelPKInvite(matchId) }.apply {
                        setTextColor(Color.WHITE); background = pillBg(0x66FFFFFF, 22)
                    }, LinearLayout.LayoutParams(0, dp(42), 1f))
                }
                inviteCard.addView(actions, LinearLayout.LayoutParams(-1, -2))
            } else {
                val msg = when (status) {
                    "rejected" -> "رفض $calleeName دعوة التحدّي"
                    "expired" -> "انتهت مهلة الدعوة دون ردّ"
                    else -> "تم إلغاء التحدّي"
                }
                inviteCard.addView(label(msg, 15f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
            }
        }

        // ---- 3 / 2 / 1 splash with both avatars
        private fun buildCountdown(m: JSONObject) {
            if (countdownBuilt) return
            countdownBuilt = true
            val isA = streamId == m.optString("stream_a_id")
            val mineAv = m.optString(if (isA) "avatar_a" else "avatar_b").takeIf { it != "null" }.orEmpty()
            val oppAv = m.optString(if (isA) "avatar_b" else "avatar_a").takeIf { it != "null" }.orEmpty()

            val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER; layoutDirection = View.LAYOUT_DIRECTION_LTR }
            fun side(name: String, av: String, ring: Int) = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(profileAvatar(name, av, 84, ring, 3), LinearLayout.LayoutParams(dp(84), dp(84)))
                addView(label(name, 13f).apply {
                    typeface = Typeface.DEFAULT_BOLD; isSingleLine = true; maxWidth = dp(110)
                    ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0)
                })
            }
            row.addView(side(mineName, mineAv, 0xFFFF9800.toInt()), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(ctx).apply {
                text = "VS"; textSize = 30f; setTextColor(GOLD); gravity = Gravity.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC); setShadowLayer(8f, 0f, 3f, 0xFF7A3E00.toInt())
            }, LinearLayout.LayoutParams(dp(70), -2))
            row.addView(side(oppName, oppAv, 0xFF29B6F6.toInt()), LinearLayout.LayoutParams(0, -2, 1f))
            countdownLayer.addView(row, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { bottomMargin = dp(110); leftMargin = dp(12); rightMargin = dp(12) })

            countNumber.apply {
                textSize = 84f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC); setShadowLayer(14f, 0f, 4f, 0xFFFF6F00.toInt())
            }
            countdownLayer.addView(countNumber, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = dp(150) })
        }

        // ---- final result
        private fun buildResult(m: JSONObject, isA: Boolean) {
            if (resultBuilt) return
            resultBuilt = true
            val winner = pkClean(m.optString("winner_user_id"))
            val myHost = m.optString(if (isA) "host_a_id" else "host_b_id")
            val title: String; val color: Int
            when {
                winner == null -> { title = "🤝 تعادل"; color = 0xFFB0BEC5.toInt() }
                winner == myHost -> { title = if (isHost) "🏆 فزت بالتحدّي!" else "👑 $mineName فاز"; color = GOLD }
                else -> { title = if (isHost) "خسرت هذه الجولة" else "👑 $oppName فاز"; color = 0xFF4FC3F7.toInt() }
            }
            resultCard.removeAllViews()
            resultCard.addView(label(title, 24f, color).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
            resultCard.addView(label("%,d  :  %,d".format(lastMine, lastOpp), 20f, Color.WHITE).apply {
                typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
            })
            resultCard.addView(label("$mineName  VS  $oppName", 12f, Color.LTGRAY).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0)
            })
            resultCard.scaleX = 0.5f; resultCard.scaleY = 0.5f; resultCard.alpha = 0f
            resultCard.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(450)
                .setInterpolator(android.view.animation.OvershootInterpolator()).start()
        }

        private fun floatDelta(delta: Long, mineSide: Boolean) {
            if (delta <= 0) return
            val tv = TextView(ctx).apply {
                text = "+%,d".format(delta); textSize = 20f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (mineSide) 0xFFFFC107.toInt() else 0xFF4FC3F7.toInt())
                setShadowLayer(6f, 0f, 2f, Color.BLACK)
            }
            val lp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or (if (mineSide) Gravity.LEFT else Gravity.RIGHT)).apply {
                topMargin = pkTopPx() + dp(40)
                if (mineSide) leftMargin = dp(16) else rightMargin = dp(16)
            }
            floatLayer.addView(tv, lp)
            tv.animate().translationY(-dp(70).toFloat()).alpha(0f).setDuration(1300)
                .withEndAction { floatLayer.removeView(tv) }.start()
        }

        /** Called every 250 ms. */
        fun tick() {
            val now = pkNow()
            when (status) {
                "pending" -> {
                    val exp = if (expiresMs > 0) expiresMs else pendingSeenAt + PK_INVITE_TIMEOUT_MS - (System.currentTimeMillis() - now)
                    val left = (exp - now).coerceAtLeast(0L)
                    inviteProgress?.scaleX = (left.toFloat() / PK_INVITE_TIMEOUT_MS).coerceIn(0f, 1f)
                    inviteSecs?.text = "${(left + 999) / 1000} ث"
                }
                "countdown" -> {
                    val sec = ((startMs - now + 999) / 1000).toInt().coerceAtLeast(0)
                    if (sec != lastCount) {
                        lastCount = sec
                        countNumber.text = if (sec > 0) "$sec" else "GO!"
                        countNumber.scaleX = 1.8f; countNumber.scaleY = 1.8f; countNumber.alpha = 0f
                        countNumber.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).start()
                    }
                }
                "active" -> {
                    val remaining = ((endMs - now).coerceAtLeast(0L) / 1000).toInt()
                    timerText.text = String.format("%02d:%02d", remaining / 60, remaining % 60)
                    val urgent = remaining <= 30
                    timerText.setTextColor(if (urgent) PINK else Color.WHITE)
                    if (remaining <= 10 && remaining != lastSecPulse) {
                        lastSecPulse = remaining
                        timerPill.scaleX = 1.18f; timerPill.scaleY = 1.18f
                        timerPill.animate().scaleX(1f).scaleY(1f).setDuration(300).start()
                        timerPill.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                "completed" -> {
                    timerText.text = "00:00"
                    timerText.setTextColor(Color.WHITE)
                    if (terminalAt > 0 && System.currentTimeMillis() - terminalAt > 7000) pkDismiss(matchId)
                }
                "rejected", "expired", "cancelled" ->
                    if (terminalAt > 0 && System.currentTimeMillis() - terminalAt > 3500) pkDismiss(matchId)
            }
        }
    }

    // ----------------------------------------------------------- user actions
    private fun onPKButton() {
        if (!isHost || streamId.isBlank()) return
        val m = pkLastMatch
        val status = m?.optString("status").orEmpty()
        when (status) {
            "countdown", "active" -> AlertDialog.Builder(this)
                .setTitle("إنهاء التحدّي")
                .setMessage("هل تريد إنهاء التحدّي الآن؟ سيتم احتساب النتيجة الحالية.")
                .setPositiveButton("إنهاء") { _, _ -> endPKNow(m!!.optString("id")) }
                .setNegativeButton("متابعة", null).show()
            "pending" -> {
                val iAmInvitee = streamId == m!!.optString("stream_b_id")
                if (iAmInvitee) Toast.makeText(this, "اضغط قبول أو رفض على بطاقة الدعوة", Toast.LENGTH_SHORT).show()
                else cancelPKInvite(m.optString("id"))
            }
            else -> choosePKOpponent()
        }
    }

    private fun choosePKOpponent() {
        if (!isHost || streamId.isBlank()) return
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) { AuthApi.get("/api/public-live/streams", authToken) }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر تحميل البثوث"))
                val streams = response.body.optJSONArray("streams") ?: JSONArray()
                val ids = ArrayList<String>()
                val labels = ArrayList<String>()
                for (i in 0 until streams.length()) {
                    val item = streams.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (id.isBlank() || id == streamId) continue
                    ids.add(id)
                    val viewers = item.optInt("viewer_count", -1)
                    labels.add(item.optString("host_name", "مستخدم") + " • " + item.optString("title", "بث مباشر") +
                        if (viewers >= 0) "  👁 $viewers" else "")
                }
                if (ids.isEmpty()) {
                    Toast.makeText(this@PublicLiveActivity, "لا توجد بثوث أخرى متاحة للتحدّي", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                AlertDialog.Builder(this@PublicLiveActivity)
                    .setTitle("اختر منافس PK")
                    .setItems(labels.toTypedArray()) { _, which -> sendPKInvite(ids[which]) }
                    .setNegativeButton("إلغاء", null).show()
            } catch (e: Exception) {
                Toast.makeText(this@PublicLiveActivity, e.message ?: "تعذر تحميل البثوث", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sendPKInvite(targetStreamId: String) {
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/pk/invite",
                        JSONObject().put("target_stream_id", targetStreamId)
                            .put("duration_seconds", PK_DURATION_SECONDS), authToken)
                }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر إرسال الدعوة"))
                val match = response.body.optJSONObject("match")
                pkMatchId = match?.optString("id").orEmpty()
                pkDismissedFor = ""
                if (match != null) { pkLastMatch = match; renderPKPanel(match) }
                Toast.makeText(this@PublicLiveActivity, "تم إرسال دعوة PK، بانتظار القبول (30 ثانية)", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@PublicLiveActivity, e.message ?: "تعذر إرسال دعوة PK", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun answerPK(id: String, accept: Boolean) {
        scope.launch {
            try {
                val action = if (accept) "accept" else "reject"
                val response = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/pk/$id/$action", JSONObject(), authToken)
                }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر تنفيذ الطلب"))
                pkMatchId = id
                if (!accept) pkDismiss(id)
            } catch (e: Exception) {
                Toast.makeText(this@PublicLiveActivity, e.message ?: "تعذر تنفيذ الطلب", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun cancelPKInvite(id: String) {
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/pk/$id/cancel", JSONObject(), authToken)
                }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر إلغاء الدعوة"))
                pkDismiss(id)
            } catch (e: Exception) {
                Toast.makeText(this@PublicLiveActivity, e.message ?: "تعذر إلغاء الدعوة", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun endPKNow(id: String) {
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/pk/$id/end", JSONObject(), authToken)
                }
                if (response.status !in 200..299) throw Exception(response.body.optString("error", "تعذر إنهاء التحدّي"))
            } catch (e: Exception) {
                Toast.makeText(this@PublicLiveActivity, e.message ?: "تعذر إنهاء التحدّي", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startLivePolling() {
        livePollingJob?.cancel()
        heartbeatJob?.cancel()
        heartbeatFailures = 0

        // Keep the host/viewer lease alive independently of comment loading.
        heartbeatJob = scope.launch {
            while (isActive && streamId.isNotBlank() && !leaving) {
                try {
                    val heartbeat = withContext(Dispatchers.IO) {
                        AuthApi.post("/api/public-live/streams/$streamId/heartbeat", JSONObject(), authToken)
                    }
                    when {
                        heartbeat.status in 200..299 -> {
                            heartbeatFailures = 0
                            if (::status.isInitialized && status.visibility == View.VISIBLE) status.visibility = View.GONE
                            viewerCountLabel.text = "${heartbeat.body.optInt("viewer_count")}"
                            lastTopViewers = heartbeat.body.optJSONArray("top_viewers") ?: JSONArray()
                            refreshTopViewers(lastTopViewers)
                            onLikesChanged(heartbeat.body.optInt("likes_count"))
                            if (::trendPointsLabel.isInitialized && heartbeat.body.has("trend_points")) {
                                trendPointsLabel.text = heartbeat.body.optLong("trend_points").toString()
                            }
                            val rank = heartbeat.body.optInt("region_rank", 0)
                            if (rank > 0) { regionRankLabel?.text = ordinal(rank); regionRankChip?.visibility = View.VISIBLE }
                        }
                        heartbeat.status == 404 || heartbeat.status == 410 -> {
                            notify("انتهى البث")
                            leaveAndFinish()
                            return@launch
                        }
                        heartbeat.status == 401 -> {
                            notify("انتهت الجلسة، سجّل الدخول")
                            leaveAndFinish()
                            return@launch
                        }
                        heartbeat.status == 403 -> {
                            notify("لم يعد مسموحاً لك بالبقاء في هذا البث")
                            leaveAndFinish()
                            return@launch
                        }
                        else -> heartbeatFailures++
                    }
                } catch (_: CancellationException) {
                    return@launch
                } catch (_: Exception) {
                    heartbeatFailures++
                }

                if (heartbeatFailures >= 3 && activityInForeground) {
                    status.text = "تعذر تحديث بيانات الغرفة... البث مستمر، جاري إعادة المحاولة"
                    status.visibility = View.VISIBLE
                } else if (heartbeatFailures == 0 && status.visibility == View.VISIBLE && connected) {
                    status.visibility = View.GONE
                }
                delay(5000)
            }
        }

        // Comments are polled separately so a slow comment request cannot delay heartbeat.
        livePollingJob = scope.launch {
            while (isActive && streamId.isNotBlank() && !leaving) {
                try {
                    val response = withContext(Dispatchers.IO) {
                        AuthApi.get("/api/public-live/streams/$streamId/messages", authToken)
                    }
                    if (response.status in 200..299) renderMessages(response.body.optJSONArray("messages"))
                } catch (_: CancellationException) {
                    return@launch
                } catch (_: Exception) { }
                delay(3000)
            }
        }
    }

    private fun publicGiftArtwork(giftId: String): Int = when (giftId.lowercase()) {
        "butterfly", "crystal_butterfly" -> R.drawable.gift_crystal_butterfly
        "rose", "golden_rose", "rose_bouquet" -> R.drawable.gift_rose_bouquet
        "donut" -> R.drawable.gift_donut
        "magic_star" -> R.drawable.gift_magic_star
        "pink_kiss" -> R.drawable.gift_pink_kiss
        "magic_lantern" -> R.drawable.gift_magic_lantern
        "ruby_ring" -> R.drawable.gift_ruby_ring
        "royal_crown" -> R.drawable.gift_royal_crown
        else -> 0
    }

    private fun showPublicGiftPicker() {
        if (streamId.isBlank() || leaving) return
        if (isHost) {
            Toast.makeText(this, "أنت صاحب البث، لا يمكنك إرسال هدية لنفسك", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            try {
                val catalogResponse = withContext(Dispatchers.IO) { giftRepository.loadCatalog(authToken) }
                if (catalogResponse.status !in 200..299) {
                    Toast.makeText(this@PublicLiveActivity, catalogResponse.body.optString("error", "تعذر تحميل الهدايا"), Toast.LENGTH_LONG).show()
                    return@launch
                }
                val gifts = giftRepository.getGifts()
                if (gifts.isEmpty()) { Toast.makeText(this@PublicLiveActivity, "لا توجد هدايا متاحة حالياً", Toast.LENGTH_SHORT).show(); return@launch }
                val walletResponse = withContext(Dispatchers.IO) { AuthApi.get("/api/wallet", authToken) }
                val wallet = if (walletResponse.status in 200..299) walletResponse.body.optJSONObject("wallet") ?: walletResponse.body else null
                showPublicGiftCatalog(gifts, wallet?.optLong("recharge_coins"))
            } catch (_: Exception) { Toast.makeText(this@PublicLiveActivity, "تعذر الاتصال بخادم الهدايا", Toast.LENGTH_LONG).show() }
        }
    }

    private fun showPublicGiftCatalog(gifts: List<Gift>, coins: Long?) {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = pillBg(0xFF19151D.toInt(), 18) }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("إرسال هدية إلى $hostName", 15f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(label("🪙 " + (coins?.toString() ?: "—"), 12f, GOLD).apply { typeface = Typeface.DEFAULT_BOLD })
        content.addView(header)
        val scroll = ScrollView(this)
        val grid = GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
        gifts.forEach { gift ->
            val tile = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(5), dp(8), dp(5), dp(8)); background = pillBg(0x33FFFFFF, 12); isClickable = true; isFocusable = true }
            val art = ImageView(this).apply {
                val res = publicGiftArtwork(gift.id)
                if (res != 0) setImageResource(res) else setImageDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF49354F.toInt()); setStroke(dp(1), GOLD) })
                scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = gift.name
            }
            tile.addView(art, LinearLayout.LayoutParams(dp(58), dp(58)))
            tile.addView(label(gift.name, 11f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }.apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(-1, dp(24)))
            tile.addView(label("${gift.price} 🪙", 10f, GOLD).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, dp(20)))
            tile.setOnClickListener { showPublicGiftQuantity(gift) }
            grid.addView(tile, GridLayout.LayoutParams().apply { width = 0; height = dp(112); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
        scroll.addView(grid)
        content.addView(scroll, LinearLayout.LayoutParams(-1, dp(330)))
        AlertDialog.Builder(this).setView(content).setNegativeButton("إغلاق", null).show()
    }

    private fun showPublicGiftQuantity(gift: Gift) {
        val input = EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText("1"); gravity = Gravity.CENTER; setSelectAllOnFocus(true) }
        AlertDialog.Builder(this).setTitle(gift.name)
            .setMessage("السعر: ${gift.price} عملة للواحدة\nالمستلم: $hostName")
            .setView(input).setPositiveButton("إرسال") { _, _ ->
                val quantity = input.text.toString().toIntOrNull() ?: 0
                if (quantity !in 1..99) Toast.makeText(this, "اختر كمية من 1 إلى 99", Toast.LENGTH_SHORT).show() else sendPublicGift(gift, quantity)
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun sendPublicGift(gift: Gift, quantity: Int) {
        if (streamId.isBlank() || leaving || isHost) return
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) { giftRepository.sendPublicGift(streamId, gift.id, quantity, authToken) }
                if (response.status in 200..299) Toast.makeText(this@PublicLiveActivity, "تم إرسال ${gift.name} ×$quantity إلى $hostName", Toast.LENGTH_SHORT).show()
                else Toast.makeText(this@PublicLiveActivity, response.body.optString("error", "تعذر إرسال الهدية"), Toast.LENGTH_LONG).show()
            } catch (_: Exception) { Toast.makeText(this@PublicLiveActivity, "تعذر الاتصال بالخادم، لم نؤكد إرسال الهدية", Toast.LENGTH_LONG).show() }
        }
    }

    private fun startPublicGiftWatch() {
        giftPollingJob?.cancel(); lastPublicGiftEventId = 0L; publicGiftFeedInitialized = false
        giftPollingJob = scope.launch {
            while (isActive && connected && streamId.isNotBlank() && !leaving) {
                try {
                    val (response, events) = withContext(Dispatchers.IO) { giftRepository.loadPublicEvents(streamId, lastPublicGiftEventId, authToken) }
                    if (response.status in 200..299) {
                        if (!publicGiftFeedInitialized) { lastPublicGiftEventId = events.maxOfOrNull { it.id } ?: 0L; publicGiftFeedInitialized = true }
                        else events.forEach { event -> if (event.id > lastPublicGiftEventId) { showPublicGiftEvent(event); lastPublicGiftEventId = event.id } }
                    }
                } catch (_: CancellationException) { break } catch (_: Exception) { }
                delay(2500)
            }
        }
    }

    private fun showPublicGiftEvent(event: GiftRepository.GiftEvent) {
        val layer = overlay ?: return
        if (isFinishing || isDestroyed) return
        val card = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(8), dp(14), dp(8)); background = pillBg(0xE6221828.toInt(), 22); elevation = dp(8).toFloat() }
        val art = ImageView(this).apply { val res = publicGiftArtwork(event.giftId); if (res != 0) setImageResource(res); scaleType = ImageView.ScaleType.FIT_CENTER }
        card.addView(art, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
        card.addView(label("${event.senderName} أرسل ${event.name} ×${event.quantity}", 13f, GOLD).apply { typeface = Typeface.DEFAULT_BOLD }.apply { maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
        layer.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = dp(24); rightMargin = dp(24) })
        card.alpha = 0f; card.scaleX = 0.82f; card.scaleY = 0.82f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(DecelerateInterpolator()).withEndAction {
            card.postDelayed({ card.animate().alpha(0f).translationY(-dp(18).toFloat()).setDuration(220).withEndAction { layer.removeView(card) }.start() }, 2300)
        }.start()
    }

    private fun sendLiveComment() {
        val message = commentInput.text.toString().trim().take(500)
        if (message.isBlank() || streamId.isBlank() || leaving) return
        commentInput.isEnabled = false
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams/$streamId/messages",
                        JSONObject().put("message", message), authToken)
                }
                if (response.status !in 200..299) {
                    val error = response.body.optString("error", "تعذر إرسال التعليق")
                    Toast.makeText(this@PublicLiveActivity, error, Toast.LENGTH_SHORT).show()
                } else {
                    collapseLiveComposer()
                    if (isHost) composerRow?.visibility = View.GONE
                }
            } catch (_: Exception) {
                Toast.makeText(this@PublicLiveActivity, "تعذر الاتصال لإرسال التعليق", Toast.LENGTH_SHORT).show()
            } finally {
                commentInput.isEnabled = true
            }
        }
    }

    private fun likeLive() {
        if (streamId.isBlank() || leaving) return
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    AuthApi.post("/api/public-live/streams/$streamId/like", JSONObject(), authToken)
                }
                if (response.status in 200..299) {
                    val likes = response.body.optInt("likes_count")
                    likesCountLabel.text = "$likes"
                    updateLikesPanel(likes)
                    lastLikes = likes
                } else {
                    Toast.makeText(this@PublicLiveActivity,
                        response.body.optString("error", "تعذر تسجيل الإعجاب"), Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this@PublicLiveActivity, "تعذر تسجيل الإعجاب", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showVideo(track: VideoTrack, mirror: Boolean) {
        val liveRoom = room ?: return
        clearVideo()
        val view = TextureViewRenderer(this)
        liveRoom.initVideoRenderer(view)
        // Keep the full camera frame visible without stretching it. Mirror only the
        // host's front-camera preview; remote viewers must see the unmirrored stream.
        // Host selfie preview fills the portrait canvas using the 4:3 sensor frame;
        // remote feeds stay fit to avoid unexpectedly cropping other participants.
        view.setScalingType(
            if (mirror) RendererCommon.ScalingType.SCALE_ASPECT_FILL
            else RendererCommon.ScalingType.SCALE_ASPECT_FIT
        )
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
        if (leaving) return
        leaving = true
        livePollingJob?.cancel()
        heartbeatJob?.cancel()
        giftPollingJob?.cancel()
        pkPollingJob?.cancel()
        pkTickJob?.cancel()
        disconnectPKOpponent()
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
            releaseHostVideoPipeline()
            connected = false
            streamId = ""
            finish()
        }
    }

    private fun releaseHostVideoPipeline() {
        try { hostCameraTrack?.stopCapture() } catch (_: Exception) {}
        try { hostCameraTrack?.stop() } catch (_: Exception) {}
        try { hostCameraTrack?.dispose() } catch (_: Exception) {}
        hostCameraTrack = null
        try { beautyProcessor?.dispose() } catch (_: Exception) {}
        beautyProcessor = null
        try { liveVideoEglBase?.release() } catch (_: Exception) {}
        liveVideoEglBase = null
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (composerExpanded) {
            collapseLiveComposer(clearText = false)
            return
        }
        if (streamId.isNotBlank()) onClosePressed() else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        activityInForeground = true
        heartbeatFailures = 0
        if (connected && ::status.isInitialized) status.visibility = View.GONE
    }

    override fun onPause() {
        activityInForeground = false
        heartbeatFailures = 0
        super.onPause()
    }

    override fun onDestroy() {
        livePollingJob?.cancel()
        heartbeatJob?.cancel()
        giftPollingJob?.cancel()
        pkPollingJob?.cancel()
        pkTickJob?.cancel()
        clearVideo(); scope.cancel()
        if (connected) try { room?.disconnect() } catch (_: Exception) {}
        releaseHostVideoPipeline()
        super.onDestroy()
    }
}

// =====================================================================
//   GPU beauty + colour-grading processor (kept in this file on purpose)
// =====================================================================

/**
 * A "look" = a colour-grade preset. Add a new one here and it shows up
 * automatically in the pre-live strip and in the beauty studio sheet.
 */
data class LookPreset(
    val id: Int,
    val nameAr: String,
    val swatchA: Int,
    val swatchB: Int,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val warmth: Float = 0f,   // -1 cool .. +1 warm
    val tint: Float = 0f,     // -1 green .. +1 magenta
    val fade: Float = 0f,     // lifted blacks
    val vignette: Float = 0f,
    val shadowTone: Int = 0xFF808080.toInt(),    // grey = no change
    val highlightTone: Int = 0xFF808080.toInt(),
    val toneAmount: Float = 0f,
)

object Looks {
    val all: List<LookPreset> = listOf(
        // 0..3 keep the same meaning as the old filter indices.
        LookPreset(0, "طبيعي", 0xFFCFD8DC.toInt(), 0xFF90A4AE.toInt()),
        LookPreset(1, "دافئ", 0xFFFFB74D.toInt(), 0xFFE57373.toInt(),
            brightness = 0.02f, saturation = 1.08f, warmth = 0.55f),
        LookPreset(2, "بارد", 0xFF4FC3F7.toInt(), 0xFF5C6BC0.toInt(),
            saturation = 0.98f, warmth = -0.5f, tint = -0.05f),
        LookPreset(3, "وردي", 0xFFF8BBD0.toInt(), 0xFFF06292.toInt(),
            brightness = 0.03f, saturation = 1.05f, warmth = 0.12f, tint = 0.35f, fade = 0.04f),
        // new
        LookPreset(4, "نقي", 0xFFE0F7FA.toInt(), 0xFF80DEEA.toInt(),
            brightness = 0.05f, contrast = 1.06f, saturation = 1.12f, warmth = -0.05f),
        LookPreset(5, "سينمائي", 0xFF004D5E.toInt(), 0xFFFF9A56.toInt(),
            contrast = 1.18f, saturation = 0.92f, vignette = 0.25f,
            shadowTone = 0xFF668C99.toInt(), highlightTone = 0xFF9E8066.toInt(), toneAmount = 0.35f),
        LookPreset(6, "كلاسيك", 0xFFD7B98E.toInt(), 0xFF8D6E63.toInt(),
            contrast = 0.95f, saturation = 0.82f, warmth = 0.25f, fade = 0.12f, vignette = 0.2f),
        LookPreset(7, "باستيل", 0xFFE1BEE7.toInt(), 0xFFB3E5FC.toInt(),
            brightness = 0.07f, contrast = 0.88f, saturation = 0.85f, tint = 0.12f, fade = 0.08f),
        LookPreset(8, "ذهبي", 0xFFFFD54F.toInt(), 0xFFFF8F00.toInt(),
            brightness = 0.03f, contrast = 1.08f, saturation = 1.15f, warmth = 0.75f, vignette = 0.12f,
            highlightTone = 0xFF9E8066.toInt(), toneAmount = 0.25f),
        LookPreset(9, "أبيض وأسود", 0xFF424242.toInt(), 0xFFEEEEEE.toInt(),
            contrast = 1.15f, saturation = 0f, vignette = 0.2f),
        LookPreset(10, "حيوي", 0xFF00E5FF.toInt(), 0xFFFF4081.toInt(),
            brightness = 0.02f, contrast = 1.1f, saturation = 1.35f),
        LookPreset(11, "ليلي", 0xFF1A237E.toInt(), 0xFF7C4DFF.toInt(),
            brightness = -0.03f, contrast = 1.15f, saturation = 0.9f, warmth = -0.25f, vignette = 0.3f,
            shadowTone = 0xFF5C6699.toInt(), toneAmount = 0.3f),
    )

    fun byId(id: Int): LookPreset = all.firstOrNull { it.id == id } ?: all[0]
}

/**
 * Single-pass GPU processor: edge-preserving skin smoothing (bilateral, skin-masked),
 * skin brightening, blush, sharpening, then colour grading from a [LookPreset].
 *
 * Drop-in for the old GpuSoftFocusVideoProcessor: same constructor shape and the same
 * `enabled / strength / filterMode / dispose()` members.
 */
class ProBeautyVideoProcessor(
    private val eglBase: EglBase,
    initialStrength: Float = 0.45f,
    initialFilter: Int = 0,
) : VideoProcessor {

    // ---------- live-tweakable parameters (read every frame on the GL thread) ----------
    @Volatile var enabled: Boolean = true
    @Volatile var smooth: Float = initialStrength.coerceIn(0f, 1f)
    @Volatile var whiten: Float = 0.20f
    @Volatile var rosy: Float = 0.12f
    @Volatile var sharpen: Float = 0.25f
    @Volatile var brightness: Float = 0f          // -0.15 .. +0.15
    @Volatile var filterMode: Int = initialFilter
    @Volatile var filterIntensity: Float = 1f     // 0..1

    /** Old API name. */
    var strength: Float
        get() = smooth
        set(v) { smooth = v.coerceIn(0f, 1f) }

    // ---------- plumbing ----------
    @Volatile private var sink: VideoSink? = null
    private val thread = HandlerThread("pro-beauty-gl").also { it.start() }
    private val handler = Handler(thread.looper)
    private val pending = AtomicInteger(0)
    @Volatile private var disposed = false

    // GL objects (GL thread only)
    private var egl: EglBase? = null
    private var yuv: YuvConverter? = null
    private var progOes: Prog? = null
    private var progRgb: Prog? = null
    private val targets = ArrayList<Target>()

    private val quadPos: FloatBuffer = floatBuf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val quadTex: FloatBuffer = floatBuf(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))

    private class Prog(val id: Int, val loc: Map<String, Int>)
    private class Target(val w: Int, val h: Int, val tex: Int, val fbo: Int) { @Volatile var busy = false }

    init {
        handler.post {
            try {
                val e = EglBase.create(eglBase.eglBaseContext, EglBase.CONFIG_PIXEL_BUFFER)
                e.createDummyPbufferSurface()
                e.makeCurrent()
                egl = e
                yuv = YuvConverter()
                progOes = buildProgram(true)
                progRgb = buildProgram(false)
            } catch (t: Throwable) {
                // If GL init fails we simply pass frames through untouched.
                progOes = null; progRgb = null
            }
        }
    }

    // ---------- VideoProcessor ----------
    override fun setSink(sink: VideoSink?) { this.sink = sink }
    override fun onCapturerStarted(success: Boolean) = Unit
    override fun onCapturerStopped() = Unit

    override fun onFrameCaptured(frame: VideoFrame) {
        val out = sink ?: return
        if (disposed) return
        val buf = frame.buffer
        if (buf !is VideoFrame.TextureBuffer || progOes == null) {
            out.onFrame(frame); return
        }
        // Drop instead of building a backlog if the GPU can't keep up.
        if (pending.get() >= 2) return
        pending.incrementAndGet()
        frame.retain()
        handler.post {
            try {
                if (!disposed) process(frame, out)
            } catch (t: Throwable) {
                try { out.onFrame(frame) } catch (_: Throwable) {}
            } finally {
                frame.release()
                pending.decrementAndGet()
            }
        }
    }

    // ---------- GL thread ----------
    private fun process(frame: VideoFrame, out: VideoSink) {
        val src = frame.buffer as VideoFrame.TextureBuffer
        val w = src.width
        val h = src.height
        val isOes = src.type == VideoFrame.TextureBuffer.Type.OES
        val prog = (if (isOes) progOes else progRgb) ?: run { out.onFrame(frame); return }
        val target = acquireTarget(w, h) ?: return

        val look = Looks.byId(filterMode)
        val k = filterIntensity.coerceIn(0f, 1f)
        fun m(neutral: Float, v: Float) = neutral + (v - neutral) * k
        val beauty = enabled
        val longSide = maxOf(w, h).toFloat()
        val s = smooth.coerceIn(0f, 1f)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(prog.id)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        val texTarget = if (isOes) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES20.GL_TEXTURE_2D
        GLES20.glBindTexture(texTarget, src.textureId)
        GLES20.glUniform1i(prog.loc["uTex"]!!, 0)

        GLES20.glUniformMatrix4fv(
            prog.loc["uTexMatrix"]!!, 1, false,
            RendererCommon.convertMatrixFromAndroidGraphicsMatrix(src.transformMatrix), 0
        )
        GLES20.glUniform2f(prog.loc["uTexel"]!!, 1f / w, 1f / h)
        GLES20.glUniform1f(prog.loc["uBeautyOn"]!!, if (beauty) 1f else 0f)
        GLES20.glUniform1f(prog.loc["uSmooth"]!!, s)
        GLES20.glUniform1f(prog.loc["uRadius"]!!, (2.0f + 4.5f * s) * (longSide / 1280f))
        GLES20.glUniform1f(prog.loc["uSigma"]!!, 80f - 45f * s)
        GLES20.glUniform1f(prog.loc["uWhiten"]!!, whiten.coerceIn(0f, 1f))
        GLES20.glUniform1f(prog.loc["uRosy"]!!, rosy.coerceIn(0f, 1f))
        GLES20.glUniform1f(prog.loc["uSharpen"]!!, sharpen.coerceIn(0f, 1f))

        GLES20.glUniform1f(prog.loc["uBright"]!!, m(0f, look.brightness) + brightness.coerceIn(-0.2f, 0.2f))
        GLES20.glUniform1f(prog.loc["uContrast"]!!, m(1f, look.contrast))
        GLES20.glUniform1f(prog.loc["uSat"]!!, m(1f, look.saturation))
        GLES20.glUniform1f(prog.loc["uWarm"]!!, m(0f, look.warmth))
        GLES20.glUniform1f(prog.loc["uTint"]!!, m(0f, look.tint))
        GLES20.glUniform1f(prog.loc["uFade"]!!, m(0f, look.fade))
        GLES20.glUniform1f(prog.loc["uVig"]!!, m(0f, look.vignette))
        GLES20.glUniform1f(prog.loc["uToneAmt"]!!, m(0f, look.toneAmount))
        GLES20.glUniform3f(prog.loc["uShadow"]!!, r(look.shadowTone), g(look.shadowTone), b(look.shadowTone))
        GLES20.glUniform3f(prog.loc["uHigh"]!!, r(look.highlightTone), g(look.highlightTone), b(look.highlightTone))

        val aPos = GLES20.glGetAttribLocation(prog.id, "aPos")
        val aTex = GLES20.glGetAttribLocation(prog.id, "aTex")
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quadPos)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, quadTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aTex)

        GLES20.glBindTexture(texTarget, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        // Make sure the encoder's GL context (same share group) sees finished pixels.
        GLES20.glFinish()

        target.busy = true
        val outBuffer = TextureBufferImpl(
            w, h, VideoFrame.TextureBuffer.Type.RGB, target.tex, Matrix(),
            handler, yuv, Runnable { handler.post { target.busy = false } }
        )
        val outFrame = VideoFrame(outBuffer, frame.rotation, frame.timestampNs)
        out.onFrame(outFrame)
        outFrame.release()
    }

    private fun acquireTarget(w: Int, h: Int): Target? {
        // Drop targets of an old size once they are idle.
        val iter = targets.iterator()
        while (iter.hasNext()) {
            val t = iter.next()
            if ((t.w != w || t.h != h) && !t.busy) { destroyTarget(t); iter.remove() }
        }
        targets.firstOrNull { it.w == w && it.h == h && !it.busy }?.let { return it }
        if (targets.size >= 6) return null
        val tex = IntArray(1); GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val fbo = IntArray(1); GLES20.glGenFramebuffers(1, fbo, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex[0], 0)
        val ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        if (!ok) {
            GLES20.glDeleteFramebuffers(1, fbo, 0); GLES20.glDeleteTextures(1, tex, 0)
            return null
        }
        return Target(w, h, tex[0], fbo[0]).also { targets.add(it) }
    }

    private fun destroyTarget(t: Target) {
        GLES20.glDeleteFramebuffers(1, intArrayOf(t.fbo), 0)
        GLES20.glDeleteTextures(1, intArrayOf(t.tex), 0)
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        handler.post {
            try {
                targets.forEach { destroyTarget(it) }; targets.clear()
                progOes?.let { GLES20.glDeleteProgram(it.id) }
                progRgb?.let { GLES20.glDeleteProgram(it.id) }
                yuv?.release()
                egl?.release()
            } catch (_: Throwable) {
            } finally {
                thread.quitSafely()
            }
        }
    }

    // ---------- shaders ----------
    private fun buildProgram(oes: Boolean): Prog {
        val header = if (oes) "#extension GL_OES_EGL_image_external : require\n" else ""
        val sampler = if (oes) "samplerExternalOES" else "sampler2D"
        val vs = VERTEX
        val fs = header + FRAGMENT.replace("%SAMPLER%", sampler)
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val status = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "link: " + GLES20.glGetProgramInfoLog(p) }
        GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
        val names = listOf(
            "uTex", "uTexMatrix", "uTexel", "uBeautyOn", "uSmooth", "uRadius", "uSigma", "uWhiten", "uRosy",
            "uSharpen", "uBright", "uContrast", "uSat", "uWarm", "uTint", "uFade", "uVig", "uToneAmt",
            "uShadow", "uHigh",
        )
        return Prog(p, names.associateWith { GLES20.glGetUniformLocation(p, it) })
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] == GLES20.GL_TRUE) { "shader: " + GLES20.glGetShaderInfoLog(s) }
        return s
    }

    private fun r(c: Int) = Color.red(c) / 255f
    private fun g(c: Int) = Color.green(c) / 255f
    private fun b(c: Int) = Color.blue(c) / 255f

    private fun floatBuf(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    private companion object {
        const val VERTEX = """
attribute vec4 aPos;
attribute vec4 aTex;
uniform mat4 uTexMatrix;
varying vec2 vUv;
varying vec2 vPos;
void main() {
  gl_Position = aPos;
  vUv = (uTexMatrix * aTex).xy;
  vPos = aTex.xy;
}
"""

        const val FRAGMENT = """
precision highp float;
uniform %SAMPLER% uTex;
varying vec2 vUv;
varying vec2 vPos;
uniform vec2 uTexel;
uniform float uBeautyOn, uSmooth, uRadius, uSigma, uWhiten, uRosy, uSharpen;
uniform float uBright, uContrast, uSat, uWarm, uTint, uFade, uVig, uToneAmt;
uniform vec3 uShadow, uHigh;

float skinMask(vec3 c) {
  float cb = -0.169 * c.r - 0.331 * c.g + 0.5 * c.b + 0.5;
  float cr =  0.5   * c.r - 0.419 * c.g - 0.081 * c.b + 0.5;
  float a = smoothstep(0.28, 0.31, cb) * (1.0 - smoothstep(0.49, 0.52, cb));
  float b = smoothstep(0.50, 0.53, cr) * (1.0 - smoothstep(0.68, 0.71, cr));
  return a * b;
}

vec3 bilateral(vec3 center) {
  vec3 sum = center;
  float wsum = 1.0;
  for (int i = 0; i < 12; i++) {
    float ang = float(i) * 2.39996;
    float d = sqrt((float(i) + 0.5) / 12.0);
    vec2 off = vec2(cos(ang), sin(ang)) * d * uRadius * uTexel;
    vec3 s = texture2D(uTex, vUv + off).rgb;
    vec3 df = s - center;
    float w = exp(-dot(df, df) * uSigma) * (1.0 - d * 0.4);
    sum += s * w;
    wsum += w;
  }
  return sum / wsum;
}

void main() {
  vec3 c = texture2D(uTex, vUv).rgb;

  if (uBeautyOn > 0.5) {
    vec3 sm = bilateral(c);
    float mask = skinMask(sm);
    vec3 detail = c - sm;
    c = mix(c, sm, clamp(mask * uSmooth * 0.95, 0.0, 0.95));
    c += detail * uSharpen * 1.4 * (1.0 - mask * 0.8);
    c = mix(c, pow(max(c, vec3(0.0)), vec3(0.78)), uWhiten * mask);
    c += vec3(0.045, 0.002, 0.010) * uRosy * mask;
  }

  c += uBright;
  c = (c - 0.5) * uContrast + 0.5;
  float l = dot(c, vec3(0.299, 0.587, 0.114));
  c = mix(vec3(l), c, uSat);
  c.r += uWarm * 0.06;
  c.b -= uWarm * 0.06;
  c.g -= uTint * 0.04;
  c.r += uTint * 0.02;
  c.b += uTint * 0.02;
  c = c * (1.0 - uFade) + vec3(0.10) * uFade;

  float lum = dot(c, vec3(0.299, 0.587, 0.114));
  vec3 sh = mix(c, c * (uShadow * 2.0), uToneAmt * (1.0 - smoothstep(0.2, 0.65, lum)));
  c = mix(sh, sh * (uHigh * 2.0), uToneAmt * smoothstep(0.35, 0.85, lum));

  float dist = distance(vPos, vec2(0.5));
  c *= 1.0 - uVig * smoothstep(0.35, 0.85, dist);

  gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""
    }
}

// =====================================================================
//   PK score bar: orange (me) vs blue (opponent), animated chevrons and
//   a glowing spark at the meeting point that slides with the ratio.
// =====================================================================
class PKBarView(context: Context) : View(context) {
    private var scoreMine = 0L
    private var scoreOpp = 0L
    private var frac = 0.5f
    private var anim: android.animation.ValueAnimator? = null
    private var phase = 0f
    private val d = resources.displayMetrics.density

    private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textSize = 16f * d
        setShadowLayer(3f * d, 0f, 1f * d, 0xAA000000.toInt())
    }
    private val path = Path()

    init { layoutDirection = LAYOUT_DIRECTION_LTR; setLayerType(LAYER_TYPE_SOFTWARE, null) }

    fun setScores(mine: Long, opp: Long) {
        scoreMine = mine; scoreOpp = opp
        val total = mine + opp
        val target = if (total <= 0L) 0.5f else (mine.toFloat() / total).coerceIn(0.08f, 0.92f)
        anim?.cancel()
        anim = android.animation.ValueAnimator.ofFloat(frac, target).apply {
            duration = 650
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { frac = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        leftPaint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f,
            intArrayOf(0xFFFF8F00.toInt(), 0xFFFFD54F.toInt()), null, Shader.TileMode.CLAMP)
        rightPaint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f,
            intArrayOf(0xFF4FC3F7.toInt(), 0xFF1565C0.toInt()), null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val x = w * frac

        // left (me)
        c.save(); c.clipRect(0f, 0f, x, h); c.drawRect(0f, 0f, x, h, leftPaint)
        drawChevrons(c, 0f, x, h, +1f); c.restore()
        // right (opponent)
        c.save(); c.clipRect(x, 0f, w, h); c.drawRect(x, 0f, w, h, rightPaint)
        drawChevrons(c, x, w, h, -1f); c.restore()

        // spark at the meeting point
        glowPaint.shader = RadialGradient(x, h / 2f, h * 1.1f,
            intArrayOf(0xCCFFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawCircle(x, h / 2f, h * 1.1f, glowPaint)
        path.reset()
        val r = h * 0.62f; val rs = r * 0.22f
        path.moveTo(x, h / 2f - r); path.lineTo(x + rs, h / 2f - rs); path.lineTo(x + r, h / 2f)
        path.lineTo(x + rs, h / 2f + rs); path.lineTo(x, h / 2f + r); path.lineTo(x - rs, h / 2f + rs)
        path.lineTo(x - r, h / 2f); path.lineTo(x - rs, h / 2f - rs); path.close()
        c.drawPath(path, corePaint)

        // scores at both edges
        val base = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        textPaint.textAlign = Paint.Align.LEFT
        c.drawText("%,d".format(scoreMine), 8f * d, base, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        c.drawText("%,d".format(scoreOpp), w - 8f * d, base, textPaint)

        phase = (phase + 0.7f * d) % (26f * d)
        if (isAttachedToWindow && visibility == VISIBLE) postInvalidateOnAnimation()
    }

    /** Slanted bands flowing toward the centre: dir=+1 moves right, -1 moves left. */
    private fun drawChevrons(c: Canvas, from: Float, to: Float, h: Float, dir: Float) {
        val step = 26f * d; val bw = 12f * d; val slant = 8f * d
        var sx = from - step + (if (dir > 0) phase else -phase)
        while (sx < to + step) {
            path.reset()
            path.moveTo(sx, 0f); path.lineTo(sx + bw, 0f)
            path.lineTo(sx + bw - slant, h); path.lineTo(sx - slant, h); path.close()
            c.drawPath(path, stripePaint)
            sx += step
        }
    }
}