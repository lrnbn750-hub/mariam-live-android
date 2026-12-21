package com.mariam.live

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

/** سوق الفوانيس: الخادم وحده يحدد النتيجة والرصيد، والتطبيق يعرضها فقط. */
class GreedyGameActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val stakes = listOf(2L, 10L, 50L, 100L, 1000L)
    private val ring = listOf(0, 1, 2, 5, 8, 7, 6, 3) // مسار الضوء حول الشبكة 3×3

    private var options = listOf<JSONObject>()
    private var token = ""
    private var stake = 10L
    private var roundId = 0L
    private var wallet = 0L
    private var secondsLeft = -1
    private var open = false
    private var sending = false
    private var loading = false
    private var spinning = false
    private var active = false
    private var seenResult = -1L
    private var lit = -1

    private val night = Color.rgb(28, 22, 64)
    private val plum = Color.rgb(54, 40, 104)
    private val lantern = Color.rgb(255, 176, 59)
    private val coral = Color.rgb(255, 94, 108)
    private val cream = Color.rgb(255, 244, 222)
    private val soft = Color.rgb(184, 173, 224)

    private lateinit var balanceView: TextView
    private lateinit var roundView: TextView
    private lateinit var statusView: TextView
    private lateinit var clock: TextView
    private lateinit var historyRow: LinearLayout
    private val tiles = mutableListOf<TextView>()
    private val chips = mutableListOf<TextView>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(color: Int, radius: Int, stroke: Int = 0, width: Int = 2) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(width), stroke)
        }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

    private fun lp(w: Int, h: Int, weight: Float = 0f, margin: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(dp(margin), dp(margin), dp(margin), dp(margin)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()
        window.statusBarColor = night
        window.navigationBarColor = night

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), dp(8), dp(12), dp(20))
        }

        val header = row()
        header.addView(label("✕", 22f, cream).apply { setOnClickListener { finish() } }, lp(dp(44), dp(44)))
        header.addView(label("سوق الفوانيس", 22f, lantern, true), lp(0, dp(44), 1f))
        header.addView(label("؟", 22f, cream).apply { setOnClickListener { showHelp() } }, lp(dp(44), dp(44)))
        root.addView(header)

        roundView = label("الجولة —", 13f, soft)
        root.addView(roundView, lp(-1, dp(26)))
        root.addView(label("🏮  🏮  🏮  🏮  🏮", 20f, lantern), lp(-1, dp(36)))

        val grid = GridLayout(this).apply {
            columnCount = 3
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val side = (resources.displayMetrics.widthPixels - dp(60)) / 3
        for (cell in 0 until 9) {
            val view = label("", 14f, cream, true)
            if (cell == 4) {
                clock = view
                view.textSize = 36f
                view.background = shape(coral, 100, lantern, 5)
            } else view.background = shape(plum, 22)
            grid.addView(view, GridLayout.LayoutParams().apply {
                width = side
                height = side
                setMargins(dp(6), dp(6), dp(6), dp(6))
            })
            tiles.add(view)
        }
        root.addView(grid, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })

        statusView = label("جارٍ الاتصال...", 13f, soft)
        root.addView(statusView, lp(-1, dp(42)))

        val chipRow = row()
        stakes.forEach { amount ->
            val chip = label(amount.toString(), 14f, night, true)
            chip.setOnClickListener { stake = amount; paintChips() }
            chips.add(chip)
            chipRow.addView(chip, lp(0, dp(52), 1f, 3))
        }
        root.addView(chipRow)
        paintChips()

        balanceView = label("رصيدك: —", 17f, cream, true).apply { background = shape(plum, 26) }
        root.addView(balanceView, lp(-1, dp(52), margin = 6))

        root.addView(label("آخر الفائزين", 14f, soft), lp(-1, dp(34)))
        historyRow = row().apply { gravity = Gravity.CENTER }
        root.addView(historyRow, lp(-1, dp(48)))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(night)
            isFillViewport = true
            addView(root)
        })
    }

    private val poll = object : Runnable {
        override fun run() {
            loadState()
            ui.postDelayed(this, 2000)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (secondsLeft > 0) secondsLeft--
            paintClock()
            ui.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        active = true
        if (token.isBlank()) {
            statusView.text = "سجّل الدخول لتلعب."
            return
        }
        ui.post(poll)
        ui.postDelayed(tick, 1000)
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

    private fun loadState() {
        if (loading) return
        loading = true
        io.execute {
            try {
                val result = AuthApi.get("/api/games/greedy/state", token)
                runOnUiThread {
                    loading = false
                    if (!active) return@runOnUiThread
                    if (result.status in 200..299) apply(result.body)
                    else {
                        open = false
                        statusView.text = result.body.optString("error", "اللعبة غير متاحة حالياً.")
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    loading = false
                    open = false
                    statusView.text = "تعذر الاتصال، نعيد المحاولة..."
                }
            }
        }
    }

    private fun apply(state: JSONObject) {
        val round = state.optJSONObject("round") ?: JSONObject()
        roundId = round.optLong("id")
        open = round.optString("status") == "betting"
        secondsLeft = round.optInt("seconds_left", -1)
        wallet = state.optJSONObject("wallet")?.optLong("balance") ?: 0L
        roundView.text = "الجولة ${round.optLong("round_number")}"
        balanceView.text = "رصيدك: $wallet 🪙"
        statusView.text = if (open) "اختر قيمة ثم اضغط على الكشك" else "أُغلقت المشاركة، انتظر النتيجة"

        val array = state.optJSONArray("options")
        options = (0 until minOf(array?.length() ?: 0, ring.size)).mapNotNull { array?.optJSONObject(it) }
        paintTiles()
        paintClock()
        paintHistory(state)

        val last = state.optJSONObject("last_result")
        val number = last?.optLong("round_number") ?: 0L
        if (seenResult == -1L) seenResult = number // لا نعرض نتيجة قديمة عند الدخول
        else if (last != null && number > seenResult && !spinning) {
            seenResult = number
            spin(last)
        }
    }

    private fun paintTiles() {
        ring.forEachIndexed { i, cell ->
            val view = tiles[cell]
            val option = options.getOrNull(i)
            if (option == null) {
                view.text = ""
                view.setOnClickListener(null)
                return@forEachIndexed
            }
            val mine = option.optLong("my_stake")
            view.text = "${option.optString("emoji")}\n${option.optString("display_name_ar")}\n" +
                "×${option.optString("multiplier")}" + if (mine > 0) "\nلك $mine" else ""
            view.setTextColor(if (i == lit) night else cream)
            view.background = shape(if (i == lit) lantern else plum, 22, if (mine > 0) coral else 0, 3)
            view.setOnClickListener { placeBet(option.optLong("id")) }
        }
    }

    private fun paintClock() {
        clock.text = when {
            spinning -> "✨"
            !open -> "⏳"
            secondsLeft >= 0 -> secondsLeft.toString()
            else -> "🏮"
        }
    }

    private fun paintChips() {
        chips.forEachIndexed { i, chip ->
            val on = stakes[i] == stake
            chip.background = shape(if (on) lantern else cream, 30, if (on) coral else 0, 4)
        }
    }

    private fun paintHistory(state: JSONObject) {
        historyRow.removeAllViews()
        val history = state.optJSONArray("history") ?: return
        for (i in 0 until minOf(history.length(), 7)) {
            val id = history.optJSONObject(i)?.optLong("option_id")
            val emoji = options.find { it.optLong("id") == id }?.optString("emoji") ?: continue
            historyRow.addView(label(emoji, 20f, cream).apply {
                background = shape(plum, 30, if (i == 0) lantern else 0)
            }, lp(dp(40), dp(40), margin = 3))
        }
    }

    private fun placeBet(optionId: Long) {
        if (!open || spinning || sending || secondsLeft == 0) return
        if (stake > wallet) {
            Toast.makeText(this, "رصيدك لا يكفي", Toast.LENGTH_SHORT).show()
            return
        }
        sending = true
        val payload = JSONObject().put("round_id", roundId).put("option_id", optionId)
            .put("stake", stake).put("request_id", UUID.randomUUID().toString())
        io.execute {
            val message = try {
                val result = AuthApi.post("/api/games/greedy/entries", payload, token)
                if (result.status in 200..299) "تمت المشاركة"
                else result.body.optString("error", "لم تُقبل المشاركة")
            } catch (_: Exception) {
                "لم يصل تأكيد، تحقق من رصيدك"
            }
            runOnUiThread {
                sending = false
                if (!active) return@runOnUiThread
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                loadState()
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
            paintTiles()
            paintClock()
            if (n < total) ui.postDelayed({ step(n + 1) }, 60L + n * n / 3)
            else ui.postDelayed({
                spinning = false
                showResult(result, options.getOrNull(winner))
                lit = -1
                paintTiles()
            }, 900)
        }
        step(0)
    }

    private fun showResult(result: JSONObject, option: JSONObject?) {
        if (isFinishing || option == null) return
        val stakeTotal = result.optLong("stake")
        val payout = result.optLong("payout")
        val outcome = when {
            payout > 0 -> "ربحت $payout 🪙"
            stakeTotal > 0 -> "لم يحالفك الحظ هذه الجولة"
            else -> "لم تشارك في هذه الجولة"
        }
        AlertDialog.Builder(this)
            .setTitle("${option.optString("emoji")}  ${option.optString("display_name_ar")}")
            .setMessage(if (stakeTotal > 0) "مشاركتك: $stakeTotal\n$outcome" else outcome)
            .setPositiveButton("متابعة", null)
            .show()
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle("طريقة اللعب")
            .setMessage("اختر قيمة، ثم اضغط على كشك أو أكثر قبل انتهاء العدّاد. " +
                "إذا توقف الضوء على كشكك تربح حسب المضاعف، وإلا تخسر قيمة المشاركة.")
            .setPositiveButton("فهمت", null)
            .show()
    }
}