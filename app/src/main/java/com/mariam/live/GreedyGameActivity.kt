package com.mariam.live

import android.app.Activity
import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.time.*
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.*

/** سوق الفوانيس: الخادم يحدد الوقت والنتيجة والرصيد. */
class GreedyGameActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val values = listOf(2, 10, 100, 1000, 10000)
    private var options = listOf<JSONObject>()
    private val mine = mutableMapOf<Long, Long>()
    private var token = ""
    private var points = 10
    private var roundId = 0L
    private var open = false
    private var endsAt = 0L
    private var seen = -1L
    private var lit = -1
    private var spinning = false
    private var sending = false
    private var pendingBets = 0
    // Optimistic stakes stay visible while their requests are in flight, even if
    // the periodic state poll returns before the server has processed them.
    private val pendingMine = mutableMapOf<Pair<Long, Long>, Long>()
    private var loading = false
    private var active = false
    private var ticks = 0
    private var previousTotal = 0L
    private lateinit var totalView: TextView
    private val store by lazy { getSharedPreferences("lantern_results", MODE_PRIVATE) }

    private val night = 0xFF17213B.toInt()
    private val plum = 0xFFF2F4F8.toInt()
    private val gold = 0xFFD99A08.toInt()
    private val coral = 0xFFFF6B62.toInt()
    private val cream = 0xFF17213B.toInt()
    private val page = 0xFFFAFBFD.toInt()
    private val muted = 0xFF788196.toInt()

    private lateinit var board: Board
    private lateinit var roundView: TextView
    private lateinit var balanceView: TextView
    private lateinit var statusView: TextView
    private lateinit var historyRow: LinearLayout
    private val chips = mutableListOf<TextView>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(3), stroke)
    }
    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private fun lp(w: Int, h: Int, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(14), dp(10), dp(14), dp(22))
            setBackgroundColor(page)
        }
        val header = LinearLayout(this)
        header.addView(label("×", 25f, cream).apply {
            background = box(Color.WHITE, 16)
            setOnClickListener { finish() }
        }, lp(dp(42), dp(42)))
        header.addView(label("سوق الفوانيس", 22f, night), lp(0, dp(46), 1f))
        val headerActions = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        headerActions.addView(label("▤", 17f, gold).apply {
            background = box(Color.WHITE, 18, 0xFFE8D8B6.toInt())
            setOnClickListener { showLast() }
        }, lp(dp(34), dp(34)))
        headerActions.addView(label("؟", 19f, cream).apply {
            setOnClickListener {
                dialog("طريقة اللعب", "اختر قيمة ثم اضغط على فانوس قبل انتهاء الوقت. إذا توقف الضوء عليه تربح حسب مضاعفه، وإلا تخسر القيمة.")
            }
        }, lp(dp(34), dp(34)))
        header.addView(headerActions, lp(dp(78), dp(40)))
        root.addView(header)
        roundView = label("الجولة —", 14f, night).apply {
            background = box(0xFFF0F2F6.toInt(), 20)
        }
        root.addView(roundView, lp(-1, dp(34)))
        board = Board()
        val boardWidth = resources.displayMetrics.widthPixels - dp(28)
        root.addView(board, LinearLayout.LayoutParams(-1, (boardWidth * .94f).toInt()))
        statusView = label("اختر القيمة ثم اضغط على الفانوس", 12f, muted).apply {
            background = box(Color.WHITE, 20)
        }
        root.addView(statusView, lp(-1, dp(34)))

        totalView = label("مشاركتك في هذه الجولة: 0", 15f, night).apply {
            background = box(Color.WHITE, 18)
        }
        root.addView(totalView, lp(-1, dp(38)))

        val chipRow = LinearLayout(this)
        values.forEach { value ->
            val chip = label(value.toString(), 13f, Color.WHITE).apply {
                elevation = dp(2).toFloat()
                setOnClickListener { points = value; paintChips() }
            }
            chips.add(chip)
            chipRow.addView(chip, lp(0, dp(42), 1f))
        }
        root.addView(chipRow)
        paintChips()

        balanceView = label("🪙  الرصيد —     ＋", 16f, night).apply {
            background = box(Color.WHITE, 24, 0xFFE9C66B.toInt())
            setOnClickListener { loadWallet() }
        }
        root.addView(balanceView, lp(-1, dp(52)))
        root.addView(label("آخر النتائج", 14f, night), lp(-1, dp(32)))
        historyRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(historyRow, lp(-1, dp(62)))
         paintHistory(JSONObject())
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true
            clipToPadding = false
            addView(root)
        })
    }

    private val loop = object : Runnable {
        override fun run() {
            if (ticks % 8 == 0) loadState()
            if (ticks % 20 == 0) loadWallet()
            ticks++
            board.invalidate()
            ui.postDelayed(this, 250)
        }
    }

    override fun onResume() {
        super.onResume()
        active = true
        ticks = 0
        if (token.isBlank()) statusView.text = "سجّل الدخول لتلعب" else ui.post(loop)
    }

    override fun onPause() {
        active = false
        spinning = false
        lit = -1
        ui.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun loadWallet() = io.execute {
        try {
            val res = AuthApi.get("/api/wallet", token)
            val w = res.body.optJSONObject("wallet") ?: res.body
            if (res.status in 200..299) runOnUiThread {
                balanceView.text = "🪙  ${w.optLong("recharge_coins")}     ＋"
            }
        } catch (_: Exception) {
        }
    }

    private fun loadState() {
        if (loading) return
        loading = true
        io.execute {
            val res = try { AuthApi.get("/api/games/vegetable/state", token) } catch (_: Exception) { null }
            runOnUiThread {
                loading = false
                if (!active) return@runOnUiThread
                if (res == null || res.status !in 200..299) {
                    open = false
                    statusView.text = "تعذر الاتصال، نعيد المحاولة..."
                } else apply(res.body)
            }
        }
    }

    private fun millis(value: String): Long =
        runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .recoverCatching { LocalDateTime.parse(value.replace(' ', 'T')).toInstant(ZoneOffset.UTC).toEpochMilli() }
            .recoverCatching { value.toLong().let { if (it < 10_000_000_000L) it * 1000 else it } }
            .getOrDefault(0L)

    private fun apply(state: JSONObject) {
        val round = state.optJSONObject("round")
        val id = round?.optLong("id") ?: 0L
        if (id != roundId) {
            if (roundId != 0L) previousTotal = mine.values.sum()
            mine.clear()
        }
        roundId = id
        open = round?.optString("status") == "open"
        endsAt = when {
            round == null -> 0L
            round.has("seconds_left") -> System.currentTimeMillis() + round.optLong("seconds_left") * 1000
            else -> millis(round.optString("ends_at"))
        }
        val profit = if (state.has("today_profit")) "  •  ربح اليوم ${state.optLong("today_profit")}" else ""
        roundView.text = "الجولة ${round?.optLong("round_number") ?: "—"}$profit"
        statusView.text = if (open) "اختر القيمة ثم اضغط على الفانوس" else "بانتظار الجولة التالية"
        val array = state.optJSONArray("options")
        options = (0 until minOf(array?.length() ?: 0, 8)).mapNotNull { array?.optJSONObject(it) }
        options.forEach {
            if (it.has("my_stake")) {
                val optionId = it.optLong("id")
                mine[optionId] = it.optLong("my_stake") + (pendingMine[roundId to optionId] ?: 0L)
            }
        }
        paintTotal()

        val last = state.optJSONObject("last_result")
        val number = last?.optLong("round_number") ?: 0L
        if (seen == -1L) {
            seen = number
            if (last != null) remember(last)
        } else if (last != null && number > seen && !spinning) {
            seen = number
            // Keep the finished-round result consistent with the total that was
            // actually displayed to this player before the round changed.
            // The result endpoint's stake can be out of sync with per-option
            // my_stake snapshots, so use one source for both UI locations.
            last.put("stake", previousTotal)
            spin(last)
        }
        paintHistory(state)
    }

    private fun paintTotal() {
        totalView.text = "مشاركتك في هذه الجولة: ${mine.values.sum()}"
    }

    private fun savedIds() = store.getString("ids", "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }

    private fun remember(result: JSONObject) {
        val number = result.optLong("round_number")
        if (number <= store.getLong("round", 0L)) return
        val ids = (listOf(result.optLong("option_id")) + savedIds()).take(8)
        store.edit().putLong("round", number).putString("ids", ids.joinToString(","))
            .putString("last", result.toString()).apply()
    }

    private fun showLast() {
        val text = store.getString("last", null)
        if (text == null) {
            dialog("نتيجتي", "لم تصل نتيجة من الخادم بعد")
            return
        }
        val result = JSONObject(text)
        val option = options.find { it.optLong("id") == result.optLong("option_id") }
        val winner = option?.let { "${emoji(it)} ${it.optString("title")}" } ?: "—"
        val stake = if (result.has("stake")) result.optLong("stake").toString() else "غير متوفر"
        val payout = if (result.has("payout")) result.optLong("payout").toString() else "غير متوفر"
        dialog("الجولة ${result.optLong("round_number")}",
            "النتيجة: $winner\nمجموع مشاركتك: $stake\nربحك: $payout")
    }

    private fun emoji(option: JSONObject): String {
        val given = option.optString("emoji")
        if (given.isNotBlank()) return given
        when (option.optInt("multiplier")) {
            10 -> return "🌭"
            15 -> return "🍢"
            25 -> return "🍗"
            45 -> return "🥩"
        }
        val title = option.optString("title")
        val known = listOf("طماط" to "🍅", "جزر" to "🥕", "ذرة" to "🌽", "خيار" to "🥒", "ملفوف" to "🥬",
            "خس" to "🥬", "فلفل" to "🫑", "باذنج" to "🍆", "بطاط" to "🥔", "بصل" to "🧅", "بروكل" to "🥦")
        return known.firstOrNull { title.contains(it.first) }?.second ?: "🏮"
    }

    private fun paintChips() = chips.forEachIndexed { i, chip ->
        val on = values[i] == points
        chip.setTextColor(Color.WHITE)
        chip.background = box(if (on) gold else night, 24, 0)
    }

    private fun paintHistory(state: JSONObject) {
        val server = state.optJSONArray("history")
        val ids = if (server != null && server.length() > 0)
            (0 until server.length()).mapNotNull { server.optJSONObject(it)?.optLong("option_id") }
        else savedIds()
        historyRow.removeAllViews()
        for (i in 0 until 8) {
            val option = ids.getOrNull(i)?.let { id -> options.find { it.optLong("id") == id } }
            val icon = option?.let { emoji(it) } ?: "؟"
            val fresh = i == 0 && option != null
            historyRow.addView(label(if (fresh) "$icon\nجديد" else icon, if (fresh) 11f else 17f, gold).apply {
                background = box(plum, 18, if (fresh) gold else 0)
            }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(1), 0, dp(1), 0) })
        }
    }

    private fun choose(option: JSONObject) {
        if (!open || spinning || System.currentTimeMillis() >= endsAt) return

        val id = option.optLong("id")
        val round = roundId
        val amount = points.toLong()
        val key = round to id
        val payload = JSONObject().put("option_id", id).put("points", points)
            .put("request_key", UUID.randomUUID().toString())

        // Count every tap immediately. Network calls are queued on the single
        // background executor, so the server receives them in tap order.
        pendingBets++
        pendingMine[key] = (pendingMine[key] ?: 0L) + amount
        mine[id] = (mine[id] ?: 0L) + amount
        sending = true
        paintTotal()
        statusView.text = "جارٍ تسجيل المشاركات..."
        statusView.setTextColor(muted)

        io.execute {
            var accepted = false
            val message = try {
                val res = AuthApi.post("/api/games/vegetable/choose", payload, token)
                accepted = res.status in 200..299 && res.body.optBoolean("success")
                res.body.optString("error", res.body.optString("message", if (accepted) "تمت المشاركة" else "لم تُقبل"))
            } catch (_: Exception) {
                "لم يصل تأكيد، تحقق من رصيدك"
            }
            runOnUiThread {
                pendingBets = (pendingBets - 1).coerceAtLeast(0)
                val remainingForOption = ((pendingMine[key] ?: 0L) - amount).coerceAtLeast(0L)
                if (remainingForOption == 0L) pendingMine.remove(key)
                else pendingMine[key] = remainingForOption

                if (!accepted && round == roundId) {
                    mine[id] = ((mine[id] ?: 0L) - amount).coerceAtLeast(0L)
                    if (mine[id] == 0L) mine.remove(id)
                }
                sending = pendingBets > 0
                if (!active) return@runOnUiThread

                paintTotal()
                if (!accepted) {
                    statusView.text = message
                    statusView.setTextColor(coral)
                } else if (pendingBets == 0) {
                    statusView.text = "اختر القيمة ثم اضغط على الفانوس"
                    statusView.setTextColor(muted)
                }

                // Refresh authoritative totals once after the queued taps finish,
                // not after every tap (which used to slow down the next selection).
                if (pendingBets == 0) {
                    loadState()
                    loadWallet()
                }
            }
        }
    }

    private fun spin(result: JSONObject) {
        val winner = options.indexOfFirst { it.optLong("id") == result.optLong("option_id") }
        if (winner < 0) return
        spinning = true
        val total = options.size * 3 + winner
        fun step(n: Int) {
            lit = n % options.size
            board.invalidate()
            if (n < total) ui.postDelayed({ step(n + 1) }, 50L + n * n / 3)
            else ui.postDelayed({
                showSheet(result, options.getOrNull(winner))
                remember(result)
                spinning = false
                lit = -1
                paintHistory(JSONObject())
            }, 900)
        }
        step(0)
    }

    private fun dialog(title: String, message: String) {
        if (!isFinishing) AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("متابعة", null).show()
    }

    private fun showSheet(result: JSONObject, option: JSONObject?) {
        if (isFinishing || option == null) return
        val sheet = android.app.Dialog(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(14), dp(18), dp(20))
            background = box(Color.WHITE, 28, 0xFFFF8A3D.toInt())
        }
        card.addView(label(emoji(option), 56f, night))
        card.addView(label("نتيجة الجولة ${result.optLong("round_number")}", 18f, night), lp(-1, -2))
        card.addView(label("مشاركتك: 🪙 ${result.optLong("stake")}", 15f, night), lp(-1, -2))
        card.addView(label("ربحك: 🪙 ${result.optLong("payout")}", 20f, gold), lp(-1, -2))
        val top = result.optJSONArray("top_winners")
        val row = LinearLayout(this)
        for (i in 0 until minOf(top?.length() ?: 0, 3)) {
            val p = top!!.getJSONObject(i)
            val medal = listOf("🥇", "🥈", "🥉")[i]
            row.addView(label("$medal\n${p.optString("name")}\n🪙 ${p.optLong("payout")}", 13f, night),
                lp(0, -2, 1f))
        }
        card.addView(row, lp(-1, -2))
        card.addView(label("متابعة", 16f, Color.WHITE).apply {
            background = box(coral, 24)
            setOnClickListener { sheet.dismiss() }
        }, lp(-1, dp(48)))
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)
        sheet.setContentView(card)
        sheet.show()
        sheet.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setLayout(-1, -2)
        }
    }

    private inner class Board : View(this@GreedyGameActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

        private fun center(i: Int): PointF {
            val a = Math.toRadians(i * 45.0 - 90)
            return PointF(width / 2f + (cos(a) * width * .345).toFloat(), height / 2f + (sin(a) * width * .345).toFloat())
        }

        private fun circle(c: Canvas, x: Float, y: Float, r: Float, color: Int, stroke: Float = 0f) {
            paint.color = color
            paint.style = if (stroke > 0) Paint.Style.STROKE else Paint.Style.FILL
            paint.strokeWidth = stroke
            c.drawCircle(x, y, r, paint)
            paint.style = Paint.Style.FILL
        }

        private fun write(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int) {
            paint.color = color
            paint.textSize = size
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText(value, x, y, paint)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val cx = w / 2
            val cy = height / 2f
            val r = w * .115f
            circle(canvas, cx, cy, w * .345f, 0xFFFFE8BF.toInt(), w * .010f)
            options.forEachIndexed { i, option ->
                val p = center(i)
                val stake = mine[option.optLong("id")] ?: 0L
                val rim = when (option.optInt("multiplier")) {
                    10 -> 0xFF2F80ED.toInt()
                    15 -> 0xFF9B51E0.toInt()
                    25 -> 0xFFFF7A1A.toInt()
                    45 -> 0xFFE5383B.toInt()
                    else -> 0xFF27AE60.toInt()
                }
                paint.setShadowLayer(w * .018f, 0f, w * .008f, 0x260F1B35)
                circle(canvas, p.x, p.y, r, if (i == lit) 0xFFFFF4D4.toInt() else Color.WHITE)
                paint.clearShadowLayer()
                circle(canvas, p.x, p.y, r, rim, w * if (stake > 0) .016f else .010f)
                write(canvas, emoji(option), p.x, p.y - r * .10f, r * .66f, night)
                write(canvas, "×${option.optString("multiplier")}", p.x, p.y + r * .48f, r * .32f, night)
                if (stake > 0) write(canvas, "🪙$stake", p.x, p.y + r * .76f, r * .19f, muted)
            }
            val left = ((endsAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
            val big = w * .175f
            paint.shader = LinearGradient(cx, cy - big, cx, cy + big,
                0xFFFF8A3D.toInt(), 0xFFFF4D6D.toInt(), Shader.TileMode.CLAMP)
            circle(canvas, cx, cy, big, Color.WHITE)
            paint.shader = null
            paint.color = 0xFFFFC233.toInt()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w * .018f
            val sweep = if (open) 360f * (left / 20f).coerceAtMost(1f) else 360f
            canvas.drawArc(cx - big, cy - big, cx + big, cy + big, -90f, sweep, false, paint)
            paint.style = Paint.Style.FILL
            write(canvas, if (spinning) "السحب" else if (open) "اختر الآن" else "انتظر", cx, cy - w * .06f, w * .042f, Color.WHITE)
            write(canvas, if (spinning) "✨" else if (open) left.toString() else "⏳", cx, cy + w * .09f, w * .13f, Color.WHITE)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_UP) {
                val hit = options.firstOrNull { option ->
                    val index = options.indexOf(option)
                    val p = center(index)
                    hypot(event.x - p.x, event.y - p.y) <= width * .115f
                }
                if (hit != null) choose(hit)
            }
            return true
        }
    }
}