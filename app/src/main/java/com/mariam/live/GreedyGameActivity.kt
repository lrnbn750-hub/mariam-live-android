package com.mariam.live
import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class GreedyGameActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private val options = mutableListOf<JSONObject>()
    private val stakes = listOf(2L, 10L, 50L, 100L, 1000L)
    private var selectedOptionId = 0L
    private var selectedStake = 10L
    private var roundId = 0L
    private var roundOpen = false
    private var walletBalance = 0L
    private var token = ""
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private lateinit var balance: TextView
    private lateinit var play: TextView
    private lateinit var optionGrid: GridLayout
    private lateinit var stakeRow: LinearLayout
    private val green = Color.rgb(25, 151, 104)
    private val ink = Color.rgb(35, 39, 51)
    private val muted = Color.rgb(128, 133, 143)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }
    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(255, 248, 210))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(Color.WHITE)
        }
        header.addView(text("‹", 32f, ink, true).apply { setOnClickListener { finish() } }, lp(dp(42), dp(42)))
        header.addView(text("Greedy", 21f, ink, true), lp(0, dp(42)).apply { weight = 1f })
        header.addView(text("BAK LIVE", 13f, green, true), lp(dp(70), dp(42)))
        root.addView(header)
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.rgb(255, 207, 48))
        }
        top.addView(text("🥕  🍅  🥬  🌽  🍗  🥩", 18f, ink), lp(0, dp(42)).apply { weight = 1f })
        top.addView(text("لعبة الخضار", 13f, ink, true), lp(-2, dp(42)))
        root.addView(top)
        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        scroll.addView(body); root.addView(scroll, lp(-1, 0).apply { weight = 1f })
        status = text("جارٍ الاتصال بخادم اللعبة...", 14f, muted)
        body.addView(status, lp(-1, dp(48)))
        balance = text("رصيد المحفظة: —", 15f, ink, true)
        body.addView(balance, lp(-1, dp(42)))
        val wheel = text("🥬       🍅\n\n🥕   🥗   🌽\n\n🍗       🥩", 31f, ink).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(255, 222, 89), Color.rgb(255, 181, 38))).apply {
                shape = GradientDrawable.OVAL; setStroke(dp(7), Color.rgb(39, 100, 190))
            }
        }
        body.addView(wheel, lp(dp(250), dp(250)).apply { topMargin = dp(10); bottomMargin = dp(14) })
        body.addView(text("اختر نوع الخضار أو الطعام", 16f, ink, true), lp(-1, dp(42)))
        optionGrid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        body.addView(optionGrid, lp(-1, -2))
        body.addView(text("اختر قيمة المشاركة", 16f, ink, true), lp(-1, dp(48)))
        stakeRow = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        stakes.forEach { amount ->
            val chip = text(amount.toString(), 13f, ink, true).apply {
                background = rounded(Color.WHITE, 12, Color.rgb(210, 180, 80))
                setOnClickListener { selectedStake = amount; renderStakes(); updatePlayState() }
            }
            stakeRow.addView(chip, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                marginStart = dp(3); marginEnd = dp(3)
            })
        }
        body.addView(stakeRow, lp(-1, dp(52)))
        play = text("المشاركة غير متاحة", 16f, Color.WHITE, true).apply { background = rounded(Color.GRAY, 16) }
        body.addView(play, lp(-1, dp(54)).apply { topMargin = dp(12) })
        body.addView(text("آخر النتائج", 17f, ink, true), lp(-1, dp(48)))
        body.addView(text("تظهر النتائج بعد تفعيل خدمة اللعبة على الخادم.", 12f, muted), lp(-1, dp(36)))
        setContentView(root)
        loadState()
    }

    private fun renderStakes() {
        for (i in 0 until stakeRow.childCount) {
            stakeRow.getChildAt(i).background = rounded(
                if (stakes[i] == selectedStake) Color.rgb(255, 220, 80) else Color.WHITE,
                12, Color.rgb(210, 180, 80))
        }
    }

    private fun loadState() {
        if (token.isBlank()) { status.text = "سجّل الدخول لعرض اللعبة."; return }
        status.text = "جارٍ تحميل الجولة والخيارات من الخادم..."
        io.execute {
            try {
                val result = AuthApi.get("/api/games/greedy/state", token)
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    if (result.status !in 200..299) {
                        status.text = result.body.optString("error", "خدمة اللعبة غير مفعّلة على الخادم بعد.")
                        play.text = "اللعبة غير متاحة حالياً"
                        return@runOnUiThread
                    }
                    val round = result.body.optJSONObject("round") ?: JSONObject()
                    roundId = round.optLong("id")
                    roundOpen = round.optString("status") == "betting"
                    walletBalance = result.body.optJSONObject("wallet")?.optLong("balance") ?: 0L
                    balance.text = "رصيد المحفظة: " + walletBalance
                    status.text = "الجولة " + round.optLong("round_number") + " • " +
                        (if (roundOpen) "استقبال المشاركات" else "الجولة مغلقة")
                    options.clear()
                    val array = result.body.optJSONArray("options") ?: JSONArray()
                    for (i in 0 until array.length()) array.optJSONObject(i)?.let { options.add(it) }
                    renderOptions(); updatePlayState()
                }
            } catch (_: Exception) {
                runOnUiThread { if (!isFinishing) status.text = "تعذر الاتصال بخادم اللعبة. لم يتم خصم أي رصيد." }
            }
        }
    }

    private fun renderOptions() {
        optionGrid.removeAllViews()
        options.forEach { option ->
            val id = option.optLong("id")
            val title = option.optString("display_name_ar")
            val emoji = option.optString("emoji")
            val multiplier = option.optString("multiplier")
            val card = text("$emoji\n$title\n×$multiplier", 16f, ink, true).apply {
                background = rounded(if (id == selectedOptionId) Color.rgb(255, 222, 120) else Color.WHITE,
                    16, Color.rgb(43, 101, 185))
                setOnClickListener { selectedOptionId = id; renderOptions(); updatePlayState() }
            }
            optionGrid.addView(card, GridLayout.LayoutParams().apply {
                width = 0; height = dp(92)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
    }

    private fun updatePlayState() {
        val canPlay = roundOpen && roundId > 0 && selectedOptionId > 0 && selectedStake <= walletBalance
        play.text = if (canPlay) "تأكيد المشاركة • $selectedStake" else "المشاركة غير متاحة"
        play.background = rounded(if (canPlay) green else Color.GRAY, 16)
        play.alpha = if (canPlay) 1f else .65f
        play.isEnabled = canPlay
        play.setOnClickListener { submitEntry() }
    }

    private fun submitEntry() {
        if (!roundOpen || selectedOptionId <= 0 || roundId <= 0) return
        play.isEnabled = false; play.text = "جارٍ تأكيد المشاركة..."
        io.execute {
            try {
                val payload = JSONObject().put("round_id", roundId)
                    .put("option_id", selectedOptionId).put("stake", selectedStake)
                val result = AuthApi.post("/api/games/greedy/entries", payload, token)
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    if (result.status in 200..299) {
                        Toast.makeText(this, "تم تسجيل المشاركة من الخادم", Toast.LENGTH_SHORT).show()
                        loadState()
                    } else {
                        status.text = result.body.optString("error", "لم تُقبل المشاركة")
                        updatePlayState()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    status.text = "تعذر تأكيد المشاركة. لم يتم عرض نجاح وهمي."
                    updatePlayState()
                }
            }
        }
    }
    override fun onDestroy() { io.shutdownNow(); super.onDestroy() }
}
