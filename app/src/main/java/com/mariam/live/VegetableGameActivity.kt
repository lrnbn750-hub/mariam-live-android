package com.mariam.live

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class VegetableGameActivity : Activity() {
    private val server = "http://185.174.252.118:3000"
    private val executor = Executors.newSingleThreadExecutor()
    private val purple = Color.rgb(111, 77, 245)
    private val dark = Color.rgb(37, 35, 48)
    private val gray = Color.rgb(125, 127, 142)
    private val options = mutableListOf<JSONObject>()
    private var selectedOption = -1
    private var selectedDemoPoints = 10
    private lateinit var status: TextView
    private lateinit var roundLabel: TextView
    private lateinit var optionsGrid: GridLayout
    private lateinit var pointsLabel: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun label(value: String, size: Float, color: Int = dark, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(248, 247, 252)
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(248, 247, 252))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = label("‹", 34f, dark, true)
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(45)))
        header.addView(label("لعبة الخضار", 21f, dark, true),
            LinearLayout.LayoutParams(0, dp(45), 1f))
        header.addView(label("🥕", 27f))
        root.addView(header)

        val roundCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(Color.WHITE, 18)
            setPadding(dp(12), dp(14), dp(12), dp(14))
        }
        roundLabel = label("الجولة: جارٍ التحميل", 17f, dark, true)
        status = label("نتحقق من حالة الجولة...", 12f, gray)
        roundCard.addView(roundLabel)
        roundCard.addView(status)
        val timer = label("20", 32f, purple, true)
        val timerCaption = label("ثانية للجولة", 11f, gray)
        roundCard.addView(timer)
        roundCard.addView(timerCaption)
        val roundParams = LinearLayout.LayoutParams(-1, -2)
        roundParams.topMargin = dp(14)
        root.addView(roundCard, roundParams)

        val wheelTitle = label("اختر أحد الخيارات الثمانية", 16f, dark, true)
        wheelTitle.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        wheelTitle.setPadding(0, dp(18), 0, dp(8))
        root.addView(wheelTitle)

        optionsGrid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 2
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
        }
        root.addView(optionsGrid, LinearLayout.LayoutParams(-1, 0, 1f))

        val pointsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 16)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        pointsLabel = label("نقاط تدريب مجانية: 10", 14f, dark, true)
        pointsCard.addView(pointsLabel)
        val pointRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf(10, 50, 100, 1000).forEach { value ->
            val chip = label(value.toString(), 13f, purple, true)
            chip.background = rounded(Color.rgb(242, 239, 255), 12)
            chip.setPadding(dp(12), dp(10), dp(12), dp(10))
            val p = LinearLayout.LayoutParams(0, dp(42), 1f)
            p.setMargins(dp(3), dp(8), dp(3), 0)
            pointRow.addView(chip, p)
            chip.setOnClickListener {
                selectedDemoPoints = value
                pointsLabel.text = "نقاط تدريب مجانية: $selectedDemoPoints"
            }
        }
        pointsCard.addView(pointRow)
        val disclaimer = label("هذه نقاط تدريب محلية فقط، لا تُشترى ولا تُحوّل ولا تُسحب.", 10f, gray)
        disclaimer.setPadding(0, dp(8), 0, 0)
        pointsCard.addView(disclaimer)
        val pp = LinearLayout.LayoutParams(-1, -2)
        pp.topMargin = dp(12)
        root.addView(pointsCard, pp)

        setContentView(root)
        loadGameState()
    }

    private fun loadGameState() {
        val token = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", null)
        if (token.isNullOrBlank()) {
            status.text = "انتهت جلسة الدخول. سجّل الدخول من جديد."
            return
        }
        executor.execute {
            try {
                val connection = URL("$server/api/games/vegetable/state")
                    .openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 12000
                connection.readTimeout = 12000
                connection.setRequestProperty("Authorization", "Bearer $token")
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream.bufferedReader().use { it.readText() }
                connection.disconnect()
                if (code !in 200..299) throw Exception("HTTP $code")
                val json = JSONObject(body)
                val list = json.optJSONArray("options")
                val loaded = mutableListOf<JSONObject>()
                if (list != null) for (i in 0 until list.length()) loaded.add(list.getJSONObject(i))
                runOnUiThread {
                    options.clear()
                    options.addAll(loaded)
                    renderOptions()
                    val round = json.optJSONObject("round")
                    if (round == null) {
                        roundLabel.text = "لا توجد جولة نشطة حالياً"
                        status.text = "تم الاتصال بالسيرفر • بانتظار بدء الجولة"
                    } else {
                        roundLabel.text = "الجولة رقم ${round.optLong("round_number")}"
                        status.text = "حالة الجولة: ${round.optString("status")}"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "تعذر تحميل اللعبة: ${e.message}" }
            }
        }
    }

    private fun renderOptions() {
        optionsGrid.removeAllViews()
        val emojis = listOf("🍅", "🥬", "🌽", "🥕", "🌭", "🍢", "🍖", "🥩")
        options.forEachIndexed { index, option ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(
                    if (selectedOption == index) Color.rgb(235, 229, 255) else Color.WHITE,
                    16,
                    if (selectedOption == index) purple else Color.rgb(235, 234, 241)
                )
                setPadding(dp(3), dp(8), dp(3), dp(8))
            }
            tile.addView(label(emojis.getOrElse(index) { "🥕" }, 29f))
            tile.addView(label(option.optString("title"), 12f, dark, true))
            tile.addView(label("×${option.optInt("multiplier")}", 11f, purple, true))
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(112)
                columnSpec = GridLayout.spec(index % 4, 1f)
                rowSpec = GridLayout.spec(index / 4)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            optionsGrid.addView(tile, params)
            tile.setOnClickListener {
                selectedOption = index
                renderOptions()
            }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
