package com.mariam.live

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.view.animation.DecelerateInterpolator
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

/**
 * مشغل المشاهدة الجماعية (YouTube) داخل الغرفة الصوتية نفسها.
 *
 * - مكان مخصص للمشغل فوق المقاعد بتصميم BIGO: فيديو 16:9 بعرض الشاشة كاملاً (بدون حواف/زوايا)،
 *   أزرار التحكم فوق الفيديو نفسه، والمقاعد تنزل تحته وتصغر قليلاً والدردشة تأخذ المساحة المتبقية.
 *   وعند الإغلاق ترجع المقاعد لشكلها الطبيعي (بدون نافذة عائمة وبدون Activity مستقلة).
 * - تحكم بالصوت (كتم + شريط مستوى) لكل مستخدم محلياً دون التأثير على بقية الأعضاء.
 * - المالك فقط يختار الفيديو ويتحكم بالتشغيل/الإيقاف/التقديم.
 * - الأعضاء يشاهدون متزامنين مع المالك (نفس endpoints القديمة، بدون أي تغيير في الخادم).
 * - لا يلمس LiveKit ولا المقاعد ولا الدردشة ولا الهدايا.
 */
class RoomWatchPlayer(
    private val activity: Activity,
    /** المكان المخصص (FrameLayout ارتفاعه 0 داخل صفحة الغرفة، بين الهيدر والمقاعد). */
    private val host: FrameLayout,
    /** شبكة المقاعد: تُصغَّر قليلاً أثناء المشاهدة وتعود طبيعية عند الإغلاق. */
    private val anchorProvider: () -> View?,
    private val roomId: String,
    private val token: String,
    private val isOwnerHint: () -> Boolean
) {
    private companion object {
        val ID_REGEX = Regex("[A-Za-z0-9_-]{11}")
        const val EMBED_ORIGIN = "https://nokiraq.duckdns.org"
        const val HEARTBEAT_MS = 5000L
        /** مقدار تصغير المقاعد أثناء المشاهدة (1.0 = بدون تصغير). في BIGO ≈ 0.85. */
        const val SEAT_SCALE = 0.92f
        /** أقصى ارتفاع للفيديو كنسبة من ارتفاع الشاشة (حماية للشاشات القصيرة). */
        const val MAX_VIDEO_SCREEN_FRACTION = 0.30f
        /** يصعد الفيديو هذا المقدار فوق بداية محتوى الصفحة ليلتصق بصف المشاهدين مباشرة. */
        const val TOP_OVERLAP_DP = 10
        /** فراغ أسفل الفيديو؛ مع هامش شبكة المقاعد 8dp يصبح الإجمالي 16dp مثل BIGO. */
        const val VIDEO_GAP_DP = 8
        const val PREF_VOLUME = "watch_volume"
        const val PREF_VOLUME_LAST = "watch_volume_last"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // ---- views ----
    private var panelWindow: FrameLayout? = null
    private var web: WebView? = null
    private var emptyView: TextView? = null
    private var topBar: LinearLayout? = null
    private var bottomBar: FrameLayout? = null
    private var centerBar: LinearLayout? = null
    private var titleView: TextView? = null
    private var timeView: TextView? = null
    private var volumeIcon: WatchGlyph? = null
    private var volumeSeek: SeekBar? = null
    private var playBtn: WatchGlyph? = null
    private var listBtn: WatchGlyph? = null
    private var loopBtn: WatchGlyph? = null
    private var progressLine: WatchProgressLine? = null
    private var sliderJob: Job? = null
    private var loopOn = false
    private var curDuration = 0.0
    private var scrubbing = false
    private var searchDialog: Dialog? = null

    // ---- state ----
    private var started = false
    private var released = false
    private var hostPaused = false
    private var poll: Job? = null
    private var stateRefreshInFlight = false
    private var controlsJob: Job? = null
    private var isOwner = false
    private var playerReady = false
    private var visible = false
    private var controlsShown = true
    private var initialSeen = false
    private var lastApplied = -1L
    private var videoId = ""
    private var videoTitle = ""
    private var desired = "paused"
    private var desiredTime = 0.0
    private var dismissedVideoId: String? = null
    private var playerCode = -1
    private var curTime = 0.0
    private var lastHeartbeat = 0L
    private var lastKick = 0L
    private var lastErrorToastAt = 0L
    private val thumbCache = HashMap<String, Bitmap>()

    // ---- volume (محلي لكل مستخدم ويُحفظ بين الجلسات)
    private val prefs = activity.getSharedPreferences("MariamLive", Context.MODE_PRIVATE)
    private var volume = prefs.getInt(PREF_VOLUME, 80).coerceIn(0, 100)
    private var lastVolume = prefs.getInt(PREF_VOLUME_LAST, 80).coerceIn(1, 100)

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun toast(msg: String) {
        if (!released && !activity.isFinishing) Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
    }

    // =====================================================================
    // Public API (يستدعيها RoomActivity)
    // =====================================================================

    fun start() {
        if (started || released) return
        started = true
        poll = scope.launch {
            while (isActive) {
                if (!hostPaused) refreshState()
                // Match the room's 3s visible / 5s background cadence.
                // Hidden watch panels still check occasionally so new owner playback is discovered.
                delay(if (visible) 3000L else 5000L)
            }
        }
    }

    /** زر "مشاهدة جماعية" في قائمة أدوات الغرفة. */
    fun open() {
        if (released) return
        start()
        scope.launch {
            refreshState()
            dismissedVideoId = null
            if (visible) {
                if (isOwner) showSearch() else {
                    showControls(true)
                    scheduleControlsHide()
                }
                return@launch
            }
            if (!isOwner && !ID_REGEX.matches(videoId)) {
                toast("لم يبدأ صاحب الغرفة مشاهدة أي فيديو بعد")
                return@launch
            }
            if (isOwner && !ID_REGEX.matches(videoId)) {
                showSearch()
                return@launch
            }
            show()
            pushToPlayer()
        }
    }

    fun containsTouch(rawX: Float, rawY: Float): Boolean {
        if (panelWindow == null || !visible || host.height <= 0) return false
        val loc = IntArray(2)
        host.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + host.width && rawY >= loc[1] && rawY <= loc[1] + host.height
    }

    fun onHostPause() {
        hostPaused = true
        if (visible) {
            // المالك: نوقف للجميع بدل أن يبقى الأعضاء يتقدمون بدونه.
            if (isOwner && desired == "playing") {
                desired = "paused"
                persistDetached("paused", curTime)
            }
            web?.evaluateJavascript("if(ytPlayer&&ytPlayer.pauseVideo)ytPlayer.pauseVideo()", null)
        }
        web?.onPause()
    }

    fun onHostResume() {
        hostPaused = false
        if (visible) web?.onResume()
        // إعادة مزامنة الأعضاء مع آخر حالة من الخادم.
        lastApplied = -1L
        if (started && !released) scope.launch { refreshState() }
    }

    fun release() {
        if (released) return
        released = true
        controlsJob?.cancel()
        poll?.cancel()
        scope.cancel()
        dockAnim?.cancel()
        try { applyDockFraction(0f) } catch (_: Exception) {}
        try { searchDialog?.dismiss() } catch (_: Exception) {}
        searchDialog = null
        web?.let { wv ->
            try {
                wv.removeJavascriptInterface("BakWatch")
                (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                wv.destroy()
            } catch (_: Exception) {}
        }
        web = null
        panelWindow?.let { host.removeView(it) }
        panelWindow = null
    }

    // =====================================================================
    // Server state / sync
    // =====================================================================

    private suspend fun refreshState() {
        if (released || hostPaused || stateRefreshInFlight) return
        stateRefreshInFlight = true
        try {
            val result = withContext(Dispatchers.IO) {
                AuthApi.get("/api/voice-rooms/$roomId/watch/state", token)
            }
            if (released || result.status !in 200..299) return
            val owner = if (result.body.has("is_owner")) result.body.optBoolean("is_owner", false) else isOwnerHint()
            val roleChanged = owner != isOwner
            isOwner = owner
            if (roleChanged && visible) applyRoleUi()

            val st = result.body.optJSONObject("state") ?: JSONObject()
            val updated = st.optLong("updated_at", 0L)
            val id = st.optString("video_id", "")
            val validId = ID_REGEX.matches(id)
            val pb = st.optString("playback_state", "paused")
            val time = st.optDouble("current_time", 0.0).let { if (it.isNaN()) 0.0 else it }
            val title = st.optString("video_title", "")
            if (title.isNotBlank() && title != "null") videoTitle = title

            if (!initialSeen) {
                // أول قراءة بعد دخول الغرفة: نُظهر المشغل تلقائياً فقط إذا كان هناك فيديو يعمل الآن.
                initialSeen = true
                lastApplied = updated
                videoId = if (validId) id else ""
                desired = pb
                desiredTime = time
                if (validId && pb == "playing") {
                    show()
                    pushToPlayer()
                }
                return
            }

            if (updated > 0 && updated != lastApplied) {
                lastApplied = updated
                if (pb == "stopped" || !validId) {
                    desired = "stopped"
                    if (!isOwner && visible) hide(localDismiss = false)
                    return
                }
                val newVideo = id != videoId
                videoId = id
                desired = pb
                desiredTime = time
                if (isOwner) { updateTitle(); return } // المالك هو مصدر الحقيقة
                if (!visible) {
                    if (dismissedVideoId == id && !newVideo) return
                    if (dismissedVideoId != null && dismissedVideoId != id) dismissedVideoId = null
                    show()
                }
                updateTitle()
                pushToPlayer()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // نتجاهل أخطاء الشبكة المؤقتة، المحاولة التالية خلال ثوانٍ.
        } finally {
            stateRefreshInFlight = false
        }
    }

    private fun pushToPlayer() {
        val wv = web ?: return
        if (!playerReady || !ID_REGEX.matches(videoId)) return
        val state = if (desired == "playing") "playing" else "paused"
        val js = "applyRemoteState(" + JSONObject.quote(videoId) + "," + JSONObject.quote(state) + "," +
            desiredTime + "," + lastApplied + ")"
        wv.evaluateJavascript(js, null)
    }

    private suspend fun putState(state: String, time: Double, id: String, title: String): Boolean {
        return try {
            val payload = JSONObject()
                .put("video_id", id)
                .put("video_title", title)
                .put("playback_state", state)
                .put("current_time", time.coerceIn(0.0, 86400.0))
            val r = withContext(Dispatchers.IO) {
                AuthApi.put("/api/voice-rooms/$roomId/watch/state", payload, token)
            }
            r.status in 200..299
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun persist(state: String, time: Double, id: String = videoId, title: String = videoTitle) {
        if (!isOwner || !ID_REGEX.matches(id)) return
        scope.launch {
            val ok = putState(state, time, id, title)
            if (!ok) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastErrorToastAt > 8000) {
                    lastErrorToastAt = now
                    toast("تعذر مزامنة التشغيل مع الأعضاء")
                }
            }
        }
    }

    /** يُرسل حتى لو أُغلقت الشاشة/الغرفة مباشرة بعده (لا يرتبط بـ scope الخاص بالمشغل). */
    private fun persistDetached(state: String, time: Double) {
        val id = videoId
        val title = videoTitle
        if (!isOwner || !ID_REGEX.matches(id)) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { putState(state, time, id, title) }
    }

    /** المالك يغلق المشغل: نحاول إيقاف المشاهدة عند الجميع. */
    private fun stopForEveryone() {
        val id = videoId
        val title = videoTitle
        val time = curTime
        desired = "stopped"
        if (!isOwner || !ID_REGEX.matches(id)) return
        scope.launch {
            // "stopped" يخفي المشغل عند الأعضاء. إن رفضه الخادم نرجع إلى "paused" (قيمة مدعومة أصلاً).
            if (!putState("stopped", time, id, title)) putState("paused", time, id, title)
        }
    }

    // =====================================================================
    // Docked window: مكان مخصص فوق المقاعد (المقاعد تصغر قليلاً وتعود عند الإغلاق)
    // =====================================================================

    private var dockAnim: ValueAnimator? = null
    private var dockFraction = 0f
    private var dockHeightPx = 0

    private fun availWidth(): Int {
        if (host.width > 0) return host.width
        val p = host.parent as? View ?: return 0
        return p.width
    }

    /** فيديو 16:9 بعرض الشاشة كاملاً (مثل BIGO)، مع سقف للارتفاع للشاشات القصيرة. */
    private fun videoSize(): Pair<Int, Int> {
        val w = availWidth().coerceAtLeast(dp(220))
        val maxH = (activity.resources.displayMetrics.heightPixels * MAX_VIDEO_SCREEN_FRACTION).toInt()
        val h = (w * 9 / 16).coerceAtMost(maxH)
        return w to h
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun ensureWindow(): FrameLayout {
        panelWindow?.let { return it }
        val (_, vh) = videoSize()
        val accent = Color.rgb(255, 75, 90)

        // نخرج المشغل من حشوة صفحة الغرفة (12dp) ليلتصق بحافتي الشاشة.
        (host.parent as? ViewGroup)?.let { p ->
            p.clipToPadding = false
            p.clipChildren = false
            (host.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.leftMargin = -p.paddingLeft
                lp.rightMargin = -p.paddingRight
                host.layoutParams = lp
            }
        }

        val box = FrameLayout(activity).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(Color.BLACK)
            alpha = 0f
        }

        val wv = WebView(activity).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // الأعضاء لا يضغطون على الفيديو، لذلك يجب السماح بالتشغيل التلقائي.
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(Bridge(), "BakWatch")
            loadDataWithBaseURL("$EMBED_ORIGIN/", playerHtml(), "text/html", "UTF-8", null)
        }
        web = wv
        box.addView(wv, FrameLayout.LayoutParams(-1, -1))

        val empty = TextView(activity).apply {
            gravity = Gravity.CENTER
            textSize = 12f
            setTextColor(Color.argb(200, 255, 255, 255))
            setPadding(dp(14), 0, dp(14), 0)
        }
        emptyView = empty
        box.addView(empty, FrameLayout.LayoutParams(-1, -1))

        // طبقة شفافة: تمنع لمس الفيديو (الأعضاء لا يتحكمون) والضغط عليها يُظهر/يُخفي الأزرار.
        val shield = View(activity)
        shield.setOnClickListener { toggleControls() }
        box.addView(shield, FrameLayout.LayoutParams(-1, -1))

        // ---- الشريط العلوي: [تشغيل/إيقاف] [قائمة] ............ [العنوان]
        val top = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(150, 0, 0, 0), Color.TRANSPARENT)
            )
            setPadding(dp(5), dp(2), dp(12), dp(18))
        }
        val powerB = plainGlyph(WatchGlyph.POWER) { onClosePressed() }
        val listB = plainGlyph(WatchGlyph.LIST) { showSearch() }
        val titleTv = TextView(activity).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.argb(170, 0, 0, 0))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            includeFontPadding = false
        }
        top.addView(powerB, LinearLayout.LayoutParams(dp(32), dp(32)))
        top.addView(listB, LinearLayout.LayoutParams(dp(32), dp(32)))
        top.addView(titleTv, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        box.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        topBar = top
        titleView = titleTv
        listBtn = listB

        // ---- وسط الفيديو (للمالك فقط): [السابق] (إيقاف/تشغيل) [التالي]
        val center = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val prevB = plainGlyph(WatchGlyph.SKIP_PREV) { ownerSeek(-10) }
        val playB = plainGlyph(WatchGlyph.PAUSE) { ownerToggle() }.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(115, 0, 0, 0))
            }
        }
        val nextB = plainGlyph(WatchGlyph.SKIP_NEXT) { ownerSeek(10) }
        center.addView(prevB, LinearLayout.LayoutParams(dp(40), dp(40)))
        center.addView(playB, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            marginStart = dp(14); marginEnd = dp(14)
        })
        center.addView(nextB, LinearLayout.LayoutParams(dp(40), dp(40)))
        box.addView(center, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        centerBar = center
        playBtn = playB

        // ---- الشريط السفلي: [صوت] [تكرار] [شريط الصوت] ............ [الوقت]
        val bottom = FrameLayout(activity).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(Color.argb(150, 0, 0, 0), Color.TRANSPARENT)            )
            setPadding(dp(5), dp(18), dp(12), dp(7))
        }
        val leftRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val volB = WatchGlyph(activity, volumeGlyphKind()).apply {
            isClickable = true
            setOnClickListener { toggleMute(); scheduleControlsHide() }
        }
        volumeIcon = volB
        val loopB = plainGlyph(WatchGlyph.LOOP) { toggleLoop() }
        loopBtn = loopB
        val slider = buildVolumeSlider().apply { visibility = View.GONE }
        volumeSeek = slider
        leftRow.addView(volB, LinearLayout.LayoutParams(dp(32), dp(32)))
        leftRow.addView(loopB, LinearLayout.LayoutParams(dp(32), dp(32)))
        leftRow.addView(slider, LinearLayout.LayoutParams(dp(110), dp(32)).apply { marginStart = dp(4) })
        bottom.addView(leftRow, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))

        val time = TextView(activity).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.argb(170, 0, 0, 0))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            text = "00:00 / 00:00"
        }
        timeView = time
        bottom.addView(time, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            bottomMargin = dp(3)
        })
        box.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        bottomBar = bottom

        // ---- خط التقدم الرفيع في أسفل الفيديو (يظهر دائماً؛ المالك فقط يستطيع السحب)
        val line = WatchProgressLine(activity).apply {
            onScrub = { scrubbing = it; if (it) controlsJob?.cancel() else scheduleControlsHide() }
            onSeek = { frac -> if (curDuration > 0) ownerSeekTo(frac * curDuration) }
        }
        progressLine = line
        box.addView(line, FrameLayout.LayoutParams(-1, dp(12), Gravity.BOTTOM))

        host.addView(box, FrameLayout.LayoutParams(-1, vh, Gravity.TOP))
        dockHeightPx = vh + dp(VIDEO_GAP_DP)
        panelWindow = box
        loopB.setTint(Color.WHITE)
        return box
    }

    // ---- شريط الصوت (محلي لكل مستخدم، لا يُزامن مع الخادم) يظهر لثوانٍ عند الضغط على أيقونة الصوت ----
    private fun buildVolumeSlider(): SeekBar {
        val accent = Color.rgb(255, 75, 90)
        return SeekBar(activity).apply {
            max = 100
            progress = volume
            setPadding(dp(10), 0, dp(10), 0)
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(110, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    volume = p
                    if (p > 0) lastVolume = p
                    refreshVolumeUi(updateSeek = false)
                    applyVolume()
                    revealVolumeSlider()
                    scheduleControlsHide()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveVolume() }
            })
        }
    }

    private fun revealVolumeSlider() {
        val sl = volumeSeek ?: return
        sl.visibility = View.VISIBLE
        sliderJob?.cancel()
        sliderJob = scope.launch {
            delay(3000)
            volumeSeek?.visibility = View.GONE
        }
    }

    private fun toggleLoop() {
        if (!isOwner) return
        loopOn = !loopOn
        loopBtn?.setTint(if (loopOn) Color.rgb(255, 75, 90) else Color.WHITE)
        toast(if (loopOn) "تم تفعيل تكرار الفيديو" else "تم إيقاف التكرار")
    }

    private fun volumeGlyphKind() = if (volume == 0) WatchGlyph.MUTE else WatchGlyph.VOLUME

    private fun refreshVolumeUi(updateSeek: Boolean) {
        volumeIcon?.let {
            val k = volumeGlyphKind()
            if (it.kind != k) {
                it.kind = k
                it.invalidate()
            }
        }
        if (updateSeek) volumeSeek?.progress = volume
    }

    private fun toggleMute() {
        if (volume > 0) {
            lastVolume = volume
            volume = 0
        } else {
            volume = lastVolume.coerceAtLeast(30)
        }
        refreshVolumeUi(updateSeek = true)
        applyVolume()
        saveVolume()
        revealVolumeSlider()
    }

    private fun applyVolume() {
        web?.evaluateJavascript("setVol($volume)", null)
    }

    private fun saveVolume() {
        prefs.edit().putInt(PREF_VOLUME, volume).putInt(PREF_VOLUME_LAST, lastVolume).apply()
    }

    private fun plainGlyph(kind: Int, onClick: () -> Unit): WatchGlyph =
        WatchGlyph(activity, kind).apply {
            isClickable = true
            setOnClickListener {
                onClick()
                scheduleControlsHide()
            }
        }

    /**
     * f = 0 → المقاعد بحجمها الطبيعي والمكان المخصص مغلق.
     * f = 1 → المكان مفتوح والمقاعد مصغّرة قليلاً (تحت المشغل).
     */
    private fun applyDockFraction(f: Float) {
        dockFraction = f
        (host.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.height = (dockHeightPx * f).toInt()
            lp.topMargin = -(dp(TOP_OVERLAP_DP) * f).toInt()
            host.layoutParams = lp
        }
        panelWindow?.alpha = ((f - 0.25f) / 0.75f).coerceIn(0f, 1f)
        anchorProvider()?.let { seats ->
            val s = 1f - (1f - SEAT_SCALE) * f
            seats.pivotX = seats.width / 2f
            seats.pivotY = 0f
            seats.scaleX = s
            seats.scaleY = s
            // التصغير بصري فقط؛ نسترجع المساحة الفارغة حتى ترتفع الدردشة بدل أن تبقى فجوة.
            val h = if (seats.height > 0) seats.height else dp(236)
            (seats.layoutParams as? ViewGroup.MarginLayoutParams)?.let { glp ->
                val mb = -(h * (1f - s)).toInt()
                if (glp.bottomMargin != mb) {
                    glp.bottomMargin = mb
                    seats.layoutParams = glp
                }
            }
        }
    }

    private fun animateDock(open: Boolean) {
        dockAnim?.cancel()
        val to = if (open) 1f else 0f
        dockAnim = ValueAnimator.ofFloat(dockFraction, to).apply {
            duration = 280
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { applyDockFraction(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: Animator) { cancelled = true }
                override fun onAnimationEnd(a: Animator) {
                    if (cancelled || released) return
                    if (!open && !visible) web?.onPause()
                }
            })
            start()
        }
    }

    private fun show() {
        if (released) return
        if (availWidth() == 0) {
            host.post { show() }
            return
        }
        ensureWindow()
        if (!visible) {
            visible = true
            web?.onResume()
            animateDock(open = true)
            showControls(true)
            scheduleControlsHide()
        }
        applyRoleUi()
        updateEmpty()
        updateTitle()
    }

    private fun hide(localDismiss: Boolean) {
        if (panelWindow == null || !visible) return
        visible = false
        if (localDismiss && videoId.isNotBlank()) dismissedVideoId = videoId
        web?.evaluateJavascript("if(ytPlayer&&ytPlayer.pauseVideo)ytPlayer.pauseVideo()", null)
        controlsJob?.cancel()
        animateDock(open = false)
    }

    private fun onClosePressed() {
        if (isOwner) {
            AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("إغلاق المشغل")
                .setMessage("سيتوقف الفيديو لدى جميع أعضاء الغرفة. هل تريد المتابعة؟")
                .setPositiveButton("إغلاق") { _, _ ->
                    stopForEveryone()
                    hide(localDismiss = false)
                }
                .setNegativeButton("إلغاء", null)
                .show()
        } else {
            hide(localDismiss = true)
        }
    }

    private fun applyRoleUi() {
        val center = centerBar
        if (center != null) {
            if (!isOwner) center.visibility = View.GONE
            else if (controlsShown) center.visibility = View.VISIBLE
        }
        listBtn?.visibility = if (isOwner) View.VISIBLE else View.GONE
        loopBtn?.visibility = if (isOwner) View.VISIBLE else View.GONE
        progressLine?.interactive = isOwner
        updatePlayPauseIcon()
        updateEmpty()
    }

    private fun updateEmpty() {
        val tv = emptyView ?: return
        if (ID_REGEX.matches(videoId)) {
            tv.visibility = View.GONE
        } else {
            tv.visibility = View.VISIBLE
            tv.text = if (isOwner) "اضغط على البحث لاختيار فيديو" else "بانتظار صاحب الغرفة لاختيار الفيديو"
        }
    }

    private fun updateTitle() {
        titleView?.text = if (videoTitle.isNotBlank()) videoTitle else "المشاهدة الجماعية"
    }

    private fun updatePlayPauseIcon() {
        val b = playBtn ?: return
        val k = if (playerCode == 1 || playerCode == 3) WatchGlyph.PAUSE else WatchGlyph.PLAY
        if (b.kind != k) {
            b.kind = k
            b.invalidate()
        }
    }

    private fun toggleControls() = if (controlsShown) showControls(false) else {
        showControls(true)
        scheduleControlsHide()
    }

    private fun showControls(show: Boolean) {
        controlsShown = show
        val bars = listOfNotNull(topBar, bottomBar, if (isOwner) centerBar else null)
        if (!show) volumeSeek?.visibility = View.GONE
        for (v in bars) {
            if (show) {
                v.visibility = View.VISIBLE
                v.animate().alpha(1f).setDuration(140).start()
            } else {
                v.animate().alpha(0f).setDuration(180).withEndAction {
                    if (!controlsShown) v.visibility = View.INVISIBLE
                }.start()
            }
        }
    }

    private fun scheduleControlsHide() {
        controlsJob?.cancel()
        controlsJob = scope.launch {
            delay(3200)
            if (visible && !scrubbing) showControls(false)
        }
    }

    // =====================================================================
    // Owner controls
    // =====================================================================

    private fun ownerToggle() {
        if (!isOwner) return
        web?.evaluateJavascript("ownerToggle()", null)
    }

    private fun ownerSeek(delta: Int) {
        if (!isOwner) return
        web?.evaluateJavascript("ownerSeek($delta)", null)
    }

    private fun ownerSeekTo(seconds: Double) {
        if (!isOwner) return
        web?.evaluateJavascript("ownerSeekTo($seconds)", null)
    }

    private fun fmtTime(sec: Double): String {
        val t = sec.toLong().coerceAtLeast(0L)
        val h = t / 3600
        val m = (t % 3600) / 60
        val ss = t % 60
        return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, ss)
        else String.format(java.util.Locale.US, "%02d:%02d", m, ss)
    }

    private fun selectVideo(id: String, title: String) {
        if (!isOwner || !ID_REGEX.matches(id)) return
        videoId = id
        videoTitle = title
        desired = "playing"
        desiredTime = 0.0
        curTime = 0.0
        dismissedVideoId = null
        lastHeartbeat = SystemClock.elapsedRealtime()
        show()
        updateEmpty()
        updateTitle()
        if (playerReady) web?.evaluateJavascript("ownerLoad(" + JSONObject.quote(id) + ")", null)
        persist("playing", 0.0, id, title)
    }

    // =====================================================================
    // JS bridge
    // =====================================================================

    private inner class Bridge {
        @JavascriptInterface
        fun onReady() {
            activity.runOnUiThread {
                if (released) return@runOnUiThread
                playerReady = true
                applyVolume()
                if (visible) pushToPlayer()
            }
        }

        @JavascriptInterface
        fun onCommand(action: String, seconds: Double) {
            activity.runOnUiThread {
                if (released) return@runOnUiThread
                lastHeartbeat = SystemClock.elapsedRealtime()
                desired = action
                desiredTime = seconds
                curTime = seconds
                persist(action, seconds)
            }
        }

        @JavascriptInterface
        fun onPlayerState(state: Int, seconds: Double) {
            activity.runOnUiThread {
                if (released) return@runOnUiThread
                playerCode = state
                updatePlayPauseIcon()
                if (state == 1) applyVolume() // المشغل أحياناً يعيد الصوت الافتراضي عند بدء فيديو جديد
                if (state == 0 && isOwner && visible) {
                    if (loopOn) {
                        web?.evaluateJavascript("ownerRestart()", null)
                    } else {
                        desired = "paused"
                        persist("paused", seconds)
                    }
                }
            }
        }

        @JavascriptInterface
        fun onTick(seconds: Double, duration: Double, state: Int) {
            activity.runOnUiThread {
                if (released) return@runOnUiThread
                playerCode = state
                curTime = seconds
                curDuration = duration
                if (!scrubbing) {
                    progressLine?.progress = if (duration > 0) (seconds / duration).toFloat() else 0f
                }
                timeView?.text = fmtTime(seconds) + " / " + fmtTime(duration)
                updatePlayPauseIcon()
                val now = SystemClock.elapsedRealtime()
                if (isOwner) {
                    // نبض مزامنة: يصحح انحراف الأعضاء ويُدخل من انضم متأخراً في الوقت الصحيح.
                    if (state == 1 && now - lastHeartbeat >= HEARTBEAT_MS) {
                        lastHeartbeat = now
                        desired = "playing"
                        persist("playing", seconds)
                    }
                } else if (visible && now - lastKick > 3000) {
                    // العضو لا يتحكم؛ إن توقف مشغله من النظام نعيده لحالة المالك.
                    if (desired == "playing" && (state == 2 || state == 5 || state == -1)) {
                        lastKick = now
                        web?.evaluateJavascript("if(ytPlayer&&ytPlayer.playVideo)ytPlayer.playVideo()", null)
                    } else if (desired != "playing" && state == 1) {
                        lastKick = now
                        web?.evaluateJavascript("if(ytPlayer&&ytPlayer.pauseVideo)ytPlayer.pauseVideo()", null)
                    }
                }
            }
        }
    }

    private fun playerHtml(): String = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"><meta name="referrer" content="origin">
        <style>html,body,#player{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style></head>
        <body><div id="player"></div>
        <script>
        var ytPlayer=null, pending=null, tickTimer=null;
        function onYouTubeIframeAPIReady(){
          ytPlayer=new YT.Player('player',{width:'100%',height:'100%',videoId:'',
            playerVars:{playsinline:1,rel:0,modestbranding:1,enablejsapi:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,origin:'$EMBED_ORIGIN'},
            events:{
              onReady:function(){
                BakWatch.onReady();
                startTick();
                if(pending){var p=pending;pending=null;if(p.owner){ownerLoad(p.id);}else{applyRemoteState(p.id,p.state,p.time,p.updated);}}
              },
              onStateChange:function(e){
                var t=0;try{t=ytPlayer.getCurrentTime()||0;}catch(x){}
                BakWatch.onPlayerState(e.data,t);
              }
            }});
        }
        function startTick(){
          if(tickTimer)return;
          tickTimer=setInterval(function(){
            if(!ytPlayer||!ytPlayer.getCurrentTime)return;
            var t=0,d=0,s=-1;
            try{t=ytPlayer.getCurrentTime()||0;d=ytPlayer.getDuration()||0;s=ytPlayer.getPlayerState();}catch(e){}
            BakWatch.onTick(t,d,s);
          },1000);
        }
        function applyRemoteState(id,state,time,updated){
          if(!ytPlayer || !ytPlayer.loadVideoById){pending={id:id,state:state,time:time,updated:updated};return;}
          var current='';
          try{current=ytPlayer.getVideoData().video_id||'';}catch(e){}
          var start=Math.max(0,time||0);
          if(id && current!==id){
            if(state==='playing'){ytPlayer.loadVideoById({videoId:id,startSeconds:start});}
            else{ytPlayer.cueVideoById({videoId:id,startSeconds:start});}
            return;
          }
          if(id && Math.abs((ytPlayer.getCurrentTime()||0)-start)>3.5){ytPlayer.seekTo(start,true);}
          if(state==='playing') ytPlayer.playVideo(); else ytPlayer.pauseVideo();
        }
        function setVol(v){
          if(!ytPlayer||!ytPlayer.setVolume)return;
          try{
            v=Math.max(0,Math.min(100,v|0));
            ytPlayer.setVolume(v);
            if(v===0){ytPlayer.mute();}
            else if(ytPlayer.isMuted&&ytPlayer.isMuted()){ytPlayer.unMute();}
          }catch(e){}
        }
        function ownerLoad(id){
          if(!ytPlayer||!ytPlayer.loadVideoById){pending={id:id,owner:true};return;}
          ytPlayer.loadVideoById(id);
        }
        function ownerToggle(){
          if(!ytPlayer)return;
          var s=ytPlayer.getPlayerState();
          if(s===1||s===3){ytPlayer.pauseVideo();BakWatch.onCommand('paused',ytPlayer.getCurrentTime()||0);}
          else{ytPlayer.playVideo();BakWatch.onCommand('playing',ytPlayer.getCurrentTime()||0);}
        }
        function ownerSeekTo(t){
          if(!ytPlayer)return;
          t=Math.max(0,t||0);
          ytPlayer.seekTo(t,true);
          var s=ytPlayer.getPlayerState();
          BakWatch.onCommand((s===1||s===3)?'playing':'paused',t);
        }
        function ownerRestart(){
          if(!ytPlayer)return;
          ytPlayer.seekTo(0,true);
          ytPlayer.playVideo();
          BakWatch.onCommand('playing',0);
        }
        function ownerSeek(delta){
          if(!ytPlayer)return;
          var t=Math.max(0,(ytPlayer.getCurrentTime()||0)+delta);
          ytPlayer.seekTo(t,true);          var s=ytPlayer.getPlayerState();
          BakWatch.onCommand((s===1||s===3)?'playing':'paused',t);
        }
        var tag=document.createElement('script');tag.src='https://www.youtube.com/iframe_api';
        document.head.appendChild(tag);
        </script></body></html>
    """.trimIndent()

    // =====================================================================
    // Search sheet (للمالك فقط)
    // =====================================================================

    @SuppressLint("SetTextI18n")
    private fun showSearch() {
        if (!isOwner || released || activity.isFinishing) return
        searchDialog?.dismiss()
        val dlg = Dialog(activity)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val muted = Color.argb(160, 255, 255, 255)
        val accent = Color.rgb(255, 75, 90)

        fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(10), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(31, 24, 54), Color.rgb(14, 12, 26))
            ).apply {
                val r = dp(26).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setStroke(dp(1), Color.argb(46, 255, 255, 255))
            }
        }
        root.addView(View(activity).apply {
            background = rounded(Color.argb(90, 255, 255, 255), 3)
        }, LinearLayout.LayoutParams(dp(40), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(12)
        })
        root.addView(tv("اختيار فيديو للمشاهدة الجماعية", 16f, Color.WHITE, true), LinearLayout.LayoutParams(-1, dp(34)))

        val searchCard = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.argb(40, 255, 255, 255), 15)
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        val input = EditText(activity).apply {
            hint = "ابحث عن فيديو أو أغنية"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(muted)
            setPadding(dp(12), 0, dp(12), 0)
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        searchCard.addView(input, LinearLayout.LayoutParams(0, dp(46), 1f))
        val goBtn = tv("بحث", 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = rounded(accent, 12)
            setPadding(dp(18), 0, dp(18), 0)
        }
        searchCard.addView(goBtn, LinearLayout.LayoutParams(-2, dp(42)))
        root.addView(searchCard, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(6); bottomMargin = dp(8) })

        val status = tv("اكتب اسم الفيديو ثم اضغط بحث", 11f, muted).apply { gravity = Gravity.CENTER }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(26)))

        val results = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        val scroll = ScrollView(activity).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        scroll.addView(results)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun addResult(item: JSONObject) {
            val id = item.optString("video_id")
            if (!ID_REGEX.matches(id)) return
            val title = item.optString("title", "فيديو")
            val channel = item.optString("channel", "")
            val thumb = item.optString("thumbnail", "")
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                background = rounded(Color.argb(34, 255, 255, 255), 13, Color.argb(48, 255, 255, 255))
                setPadding(dp(8), dp(8), dp(8), dp(8))
                isClickable = true
                setOnClickListener {
                    dlg.dismiss()
                    selectVideo(id, title)
                }
            }
            val image = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(Color.rgb(42, 47, 60), 9)
                clipToOutline = true
            }
            row.addView(image, LinearLayout.LayoutParams(dp(112), dp(66)).apply { marginEnd = dp(10) })
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
            }
            labels.addView(tv(title, 12f, Color.WHITE, true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            }, LinearLayout.LayoutParams(-1, -2))
            labels.addView(tv(channel, 10f, muted).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            }, LinearLayout.LayoutParams(-1, dp(20)))
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            results.addView(row, LinearLayout.LayoutParams(-1, dp(82)).apply { bottomMargin = dp(7) })

            if (thumb.startsWith("https://")) {
                val cached = thumbCache[thumb]
                if (cached != null) {
                    image.setImageBitmap(cached)
                } else {
                    scope.launch {
                        val bmp = withContext(Dispatchers.IO) {
                            try { URL(thumb).openStream().use { BitmapFactory.decodeStream(it) } }
                            catch (_: Exception) { null }
                        }
                        if (bmp != null) {
                            thumbCache[thumb] = bmp
                            if (dlg.isShowing) image.setImageBitmap(bmp)
                        }
                    }
                }
            }
        }

        fun runSearch() {
            val q = input.text.toString().trim()
            if (q.length < 2) {
                input.error = "اكتب حرفين على الأقل"
                return
            }
            status.text = "جارٍ البحث في YouTube..."
            results.removeAllViews()
            scope.launch {
                try {
                    val encoded = URLEncoder.encode(q, "UTF-8")
                    val r = withContext(Dispatchers.IO) {
                        AuthApi.get("/api/watch/youtube/search?q=$encoded", token)
                    }
                    if (r.status !in 200..299) throw Exception(r.body.optString("error", "فشل البحث"))
                    val items = r.body.optJSONArray("results") ?: JSONArray()
                    if (items.length() == 0) {
                        status.text = "لم نعثر على نتائج"
                        return@launch
                    }
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        addResult(item)
                    }
                    status.text = "اختر فيديو لبدء المشاهدة"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status.text = e.message ?: "تعذر البحث حالياً"
                }
            }
        }
        goBtn.setOnClickListener { runSearch() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { runSearch(); true } else false
        }

        dlg.setContentView(root)
        dlg.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0.62f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setGravity(Gravity.BOTTOM)
        }
        dlg.show()
        dlg.window?.setLayout(-1, (activity.resources.displayMetrics.heightPixels * 0.8f).toInt())
        searchDialog = dlg
    }
}

/** أيقونات المشغل مرسومة برمجياً (بدون الحاجة لأي drawables جديدة). */
private class WatchGlyph(context: Context, var kind: Int) : View(context) {
    companion object {
        const val CLOSE = 0
        const val EXPAND = 1
        const val SHRINK = 2
        const val PLAY = 3
        const val PAUSE = 4
        const val BACK = 5
        const val FWD = 6
        const val SEARCH = 7
        const val VOLUME = 8
        const val MUTE = 9
        const val POWER = 10
        const val LIST = 11
        const val SKIP_PREV = 12
        const val SKIP_NEXT = 13
        const val LOOP = 14
    }

    fun setTint(c: Int) {
        stroke.color = c
        fill.color = c
        text.color = c
        invalidate()
    }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val s = minOf(w, h) * 0.30f
        stroke.strokeWidth = minOf(w, h) * 0.075f
        when (kind) {
            CLOSE -> {
                c.drawLine(cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy + s * 0.8f, stroke)
                c.drawLine(cx - s * 0.8f, cy + s * 0.8f, cx + s * 0.8f, cy - s * 0.8f, stroke)
            }
            EXPAND -> {
                val a = s * 0.85f
                val k = s * 0.6f
                c.drawLine(cx - a, cy + a, cx + a, cy - a, stroke)
                path.reset()
                path.moveTo(cx + a - k, cy - a); path.lineTo(cx + a, cy - a); path.lineTo(cx + a, cy - a + k)
                path.moveTo(cx - a + k, cy + a); path.lineTo(cx - a, cy + a); path.lineTo(cx - a, cy + a - k)
                c.drawPath(path, stroke)
            }
            SHRINK -> {
                val a = s * 0.85f
                val d = s * 0.12f
                val k = s * 0.6f
                c.drawLine(cx - a, cy + a, cx + a, cy - a, stroke)
                path.reset()
                path.moveTo(cx + d + k, cy - d); path.lineTo(cx + d, cy - d); path.lineTo(cx + d, cy - d - k)
                path.moveTo(cx - d - k, cy + d); path.lineTo(cx - d, cy + d); path.lineTo(cx - d, cy + d + k)
                c.drawPath(path, stroke)
            }
            PLAY -> {
                path.reset()
                path.moveTo(cx - s * 0.55f, cy - s * 0.8f)
                path.lineTo(cx - s * 0.55f, cy + s * 0.8f)
                path.lineTo(cx + s * 0.85f, cy)
                path.close()
                c.drawPath(path, fill)
            }
            PAUSE -> {
                val r = s * 0.12f
                c.drawRoundRect(RectF(cx - s * 0.7f, cy - s * 0.8f, cx - s * 0.2f, cy + s * 0.8f), r, r, fill)
                c.drawRoundRect(RectF(cx + s * 0.2f, cy - s * 0.8f, cx + s * 0.7f, cy + s * 0.8f), r, r, fill)
            }
            BACK, FWD -> {
                val r = s * 0.95f
                val oval = RectF(cx - r, cy - r, cx + r, cy + r)
                val hs = s * 0.55f
                path.reset()
                if (kind == BACK) {
                    c.drawArc(oval, -70f, -290f, false, stroke)
                    // رأس السهم عند نهاية القوس (يمين) متجهاً للأعلى
                    val ex = cx + r
                    val ey = cy
                    path.moveTo(ex, ey - hs)
                    path.lineTo(ex - hs * 0.8f, ey + hs * 0.2f)
                    path.lineTo(ex + hs * 0.8f, ey + hs * 0.2f)
                } else {
                    c.drawArc(oval, -110f, 290f, false, stroke)
                    val ex = cx - r
                    val ey = cy
                    path.moveTo(ex, ey - hs)
                    path.lineTo(ex - hs * 0.8f, ey + hs * 0.2f)
                    path.lineTo(ex + hs * 0.8f, ey + hs * 0.2f)
                }
                path.close()
                c.drawPath(path, fill)
                text.textSize = s * 0.95f
                c.drawText("10", cx, cy + s * 0.33f, text)
            }
            VOLUME, MUTE -> {
                val ox = cx - s * 0.15f
                path.reset()
                path.moveTo(ox - s * 0.95f, cy - s * 0.42f)
                path.lineTo(ox - s * 0.4f, cy - s * 0.42f)
                path.lineTo(ox + s * 0.2f, cy - s * 0.9f)
                path.lineTo(ox + s * 0.2f, cy + s * 0.9f)
                path.lineTo(ox - s * 0.4f, cy + s * 0.42f)
                path.lineTo(ox - s * 0.95f, cy + s * 0.42f)
                path.close()
                c.drawPath(path, fill)
                if (kind == VOLUME) {
                    val r1 = s * 0.55f
                    val r2 = s * 1.0f
                    c.drawArc(RectF(ox + s * 0.2f - r1, cy - r1, ox + s * 0.2f + r1, cy + r1), -50f, 100f, false, stroke)
                    c.drawArc(RectF(ox + s * 0.2f - r2, cy - r2, ox + s * 0.2f + r2, cy + r2), -50f, 100f, false, stroke)
                } else {
                    val x0 = ox + s * 0.55f
                    val x1 = ox + s * 1.2f
                    c.drawLine(x0, cy - s * 0.4f, x1, cy + s * 0.4f, stroke)
                    c.drawLine(x0, cy + s * 0.4f, x1, cy - s * 0.4f, stroke)
                }
            }
            POWER -> {
                val r = s * 1.0f
                c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -60f, 300f, false, stroke)
                c.drawLine(cx, cy - r * 1.1f, cx, cy - r * 0.1f, stroke)
            }
            LIST -> {
                val dotR = stroke.strokeWidth * 0.7f
                for (i in -1..1) {
                    val y = cy + i * s * 0.75f
                    c.drawCircle(cx - s * 1.0f, y, dotR, fill)
                    c.drawLine(cx - s * 0.45f, y, cx + s * 1.0f, y, stroke)
                }
            }
            SKIP_PREV -> {
                val r = s * 0.1f
                c.drawRoundRect(RectF(cx - s * 0.95f, cy - s * 0.8f, cx - s * 0.6f, cy + s * 0.8f), r, r, fill)
                path.reset()
                path.moveTo(cx - s * 0.4f, cy)
                path.lineTo(cx + s * 0.95f, cy - s * 0.8f)
                path.lineTo(cx + s * 0.95f, cy + s * 0.8f)
                path.close()
                c.drawPath(path, fill)
            }
            SKIP_NEXT -> {
                val r = s * 0.1f
                c.drawRoundRect(RectF(cx + s * 0.6f, cy - s * 0.8f, cx + s * 0.95f, cy + s * 0.8f), r, r, fill)
                path.reset()
                path.moveTo(cx + s * 0.4f, cy)
                path.lineTo(cx - s * 0.95f, cy - s * 0.8f)
                path.lineTo(cx - s * 0.95f, cy + s * 0.8f)
                path.close()
                c.drawPath(path, fill)
            }
            LOOP -> {
                val r = s * 0.95f
                c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -40f, 270f, false, stroke)
                // رأس السهم عند نهاية القوس (زاوية 230°) متجهاً باتجاه الدوران
                val a = Math.toRadians(230.0)
                val ex = cx + r * Math.cos(a).toFloat()
                val ey = cy + r * Math.sin(a).toFloat()
                val dx = (-Math.sin(a)).toFloat()
                val dy = Math.cos(a).toFloat()
                val px = Math.cos(a).toFloat()
                val py = Math.sin(a).toFloat()
                val hs = s * 0.6f
                path.reset()
                path.moveTo(ex + dx * hs * 1.1f, ey + dy * hs * 1.1f)
                path.lineTo(ex - dx * hs * 0.2f + px * hs * 0.85f, ey - dy * hs * 0.2f + py * hs * 0.85f)
                path.lineTo(ex - dx * hs * 0.2f - px * hs * 0.85f, ey - dy * hs * 0.2f - py * hs * 0.85f)
                path.close()
                c.drawPath(path, fill)
            }
            SEARCH -> {
                val r = s * 0.62f
                c.drawCircle(cx - s * 0.18f, cy - s * 0.18f, r, stroke)
                c.drawLine(cx + s * 0.28f, cy + s * 0.28f, cx + s * 0.9f, cy + s * 0.9f, stroke)
            }
        }
    }
}

/** خط التقدم الرفيع أسفل الفيديو (مثل BIGO): خط شفاف + تعبئة بيضاء + نقطة. السحب للمالك فقط. */
private class WatchProgressLine(context: Context) : View(context) {
    var progress = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var interactive = false
    var onScrub: ((Boolean) -> Unit)? = null
    var onSeek: ((Float) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(95, 255, 255, 255) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 255, 255, 255) }
    private var dragging = false

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val thumbR = (if (dragging) 5f else 3.5f) * d
        val y = h - 4f * d
        val half = 0.8f * d
        c.drawRect(0f, y - half, w, y + half, track)
        val x = (w * progress).coerceIn(thumbR, w - thumbR)
        c.drawRect(0f, y - half, x, y + half, fill)
        c.drawCircle(x, y, thumbR, fill)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (!interactive) return false
        val frac = (e.x / width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = true
                onScrub?.invoke(true)
                progress = frac
            }
            android.view.MotionEvent.ACTION_MOVE -> progress = frac
            android.view.MotionEvent.ACTION_UP -> {
                dragging = false
                progress = frac
                onSeek?.invoke(frac)
                onScrub?.invoke(false)
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                dragging = false
                onScrub?.invoke(false)
                invalidate()
            }
        }
        return true
    }
}