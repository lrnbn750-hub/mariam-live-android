package com.mariam.live

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import java.time.Instant
import java.time.OffsetDateTime
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.Executors

/**
 * BAK LIVE Greedy game screen.
 * Game configuration and round state are loaded from the existing server API.
 * Wallet balances are displayed read-only; this screen does not modify wallet funds.
 */
class GreedyGameActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private val foods = mutableListOf<String>()
    private val optionIds = mutableListOf<Long>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var roundEndsAt: String? = null
    private var expiryRefreshRequested = false
    private val multipliers = mutableListOf<Int>()
    private var selected = -1
    private var walletCoins = 0L
    private var diamonds = 0L
    private var roundId: Long? = null
    private var roundStatus = "unknown"
    private var selectedPoints = 2
    private var submittingChoice = false
    private lateinit var balanceText: TextView
    private lateinit var timerText: TextView
    private lateinit var resultText: TextView
    private lateinit var scoreText: TextView
    private lateinit var debugText: TextView
    private lateinit var wheel: FoodWheelView
    private lateinit var refreshButton: Button
    private lateinit var submitButton: Button
    private lateinit var pointsRow: LinearLayout
    private lateinit var options: GridLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun fmt(v: Long) = NumberFormat.getInstance(Locale.US).format(v)
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            includeFontPadding = false
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(26, 18, 53)
        window.navigationBarColor = Color.WHITE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(247, 246, 251))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(Color.rgb(26, 18, 53))
        }
        val back = label("‹", 32f, Color.WHITE, true).apply { setOnClickListener { finish() } }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(44)))
        header.addView(label("لعبة الخضار", 19f, Color.WHITE, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)

        val scroll = android.widget.ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val balanceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(66, 43, 126), Color.rgb(31, 25, 68))
            ).apply { cornerRadius = dp(18).toFloat() }
        }
        balanceCard.addView(label("رصيد محفظتك الحالي", 13f, 0xFFDCD4F5.toInt()))
        balanceText = label("جارٍ تحميل الرصيد…", 23f, Color.WHITE, true)
        balanceCard.addView(balanceText, LinearLayout.LayoutParams(-1, dp(38)))
        balanceCard.addView(label("الرصيد للعرض فقط", 11f, 0xFFC7BDE6.toInt()))
        body.addView(balanceCard, LinearLayout.LayoutParams(-1, -2))

        body.addView(label("Greedy • لعبة الخضار", 22f, Color.rgb(36, 30, 58), true),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        body.addView(label("الخيارات وبيانات الجولة تُحمّل مباشرة من السيرفر", 12f, Color.rgb(120, 116, 135)),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        timerText = label("--", 28f, Color.rgb(190, 102, 29), true)
        body.addView(timerText, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })

        wheel = FoodWheelView()
        wheel.onOptionTapped = { index -> selectOption(index) }
        body.addView(wheel, LinearLayout.LayoutParams(dp(300), dp(300)).apply { topMargin = dp(4) })

        options = GridLayout(this).apply {
            columnCount = 2
            rowCount = 4
            useDefaultMargins = false
        }
        body.addView(options, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        body.addView(label("قيمة المشاركة", 14f, Color.rgb(72, 61, 96), true),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        pointsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        body.addView(pointsRow, LinearLayout.LayoutParams(-1, dp(52)))
        renderPoints()
        submitButton = Button(this).apply {
            text = "تأكيد الاختيار"; isAllCaps = false; textSize = 15f; isEnabled = false
            setOnClickListener { submitChoice() }
        }
        body.addView(submitButton, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(6) })

        resultText = label("جارٍ الاتصال بسيرفر اللعبة…", 14f, Color.rgb(72, 61, 96), true)
        body.addView(resultText, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        scoreText = label("الجولة: —", 13f, Color.rgb(107, 87, 153), true)
        body.addView(scoreText, LinearLayout.LayoutParams(-1, dp(28)))

        debugText = label("كاشف الأخطاء: بانتظار أول فحص", 11f, Color.rgb(55, 55, 65))
        debugText.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        debugText.setPadding(dp(10), dp(8), dp(10), dp(8))
        debugText.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.rgb(235, 233, 241))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), Color.rgb(190, 185, 205))
        }
        body.addView(debugText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        refreshButton = Button(this).apply {
            text = "تحديث حالة اللعبة"
            isAllCaps = false
            textSize = 15f
            setOnClickListener { loadGameState() }
        }
        body.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(10) })
        body.addView(label("المحفظة للعرض فقط؛ لا يتم تعديل رصيد العملات أو الألماس من هذه الشاشة.", 11f, Color.rgb(132, 127, 145)),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        setContentView(root)
        loadWallet()
        loadGameState()
    }

    private fun authToken(): String =
        getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()

    private fun loadWallet() {
        val token = authToken()
        if (token.isBlank()) {
            balanceText.text = "تعذر تحميل المحفظة"
            return
        }
        io.execute {
            try {
                val response = AuthApi.get("/api/wallet", token)
                val wallet = response.body.optJSONObject("wallet") ?: response.body
                if (response.status in 200..299) {
                    walletCoins = wallet.optLong("recharge_coins")
                    diamonds = wallet.optLong("earned_diamonds")
                    runOnUiThread {
                        if (!isFinishing) balanceText.text =
                            "${fmt(walletCoins)} عملة  •  ${fmt(diamonds)} ألماس"
                    }
                } else runOnUiThread {
                    if (!isFinishing) balanceText.text = "تعذر تحميل الرصيد"
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!isFinishing) balanceText.text = "تعذر الاتصال بالمحفظة"
                }
            }
        }
    }

    private fun loadGameState() {
        val token = authToken()
        if (token.isBlank()) {
            resultText.text = "انتهت جلسة الدخول. سجّل الدخول مجدداً."
            return
        }
        refreshButton.isEnabled = false
        resultText.text = "جارٍ تحميل بيانات الجولة من السيرفر…"
        debugText.text = "كاشف الأخطاء\\nالطلب: GET /api/games/vegetable/state\\nالحالة: جارٍ الاتصال…\\nرمز الدخول: " + if (token.isBlank()) "غير موجود" else "موجود (لن يتم عرضه)"
        io.execute {
            try {
                val response = AuthApi.get("/api/games/vegetable/state", token)
                val rawResponse = response.body.toString()
                if (response.status !in 200..299) {
                    throw IllegalStateException("HTTP ${response.status}")
                }
                val body = response.body
                val serverOptions = body.optJSONArray("options")
                val newFoods = mutableListOf<String>()
                val newMultipliers = mutableListOf<Int>()
                val newOptionIds = mutableListOf<Long>()
                if (serverOptions != null) {
                    for (i in 0 until serverOptions.length()) {
                        val item = serverOptions.optJSONObject(i) ?: continue
                        newFoods.add(item.optString("title"))
                        newMultipliers.add(item.optInt("multiplier"))
                        newOptionIds.add(item.optLong("id"))
                    }
                }
                val round = body.optJSONObject("round")
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    foods.clear()
                    foods.addAll(newFoods)
                    multipliers.clear()
                    multipliers.addAll(newMultipliers)
                    optionIds.clear()
                    optionIds.addAll(newOptionIds)
                    selected = -1
                    wheel.selectedIndex = -1
                    submitButton.isEnabled = false
                    renderOptions()
                    debugText.text = buildString {
                        append("كاشف الأخطاء\\n")
                        append("HTTP: ").append(response.status).append('\\n')
                        append("عدد الخيارات: ").append(newFoods.size).append('\\n')
                        append("مفتاح round موجود: ").append(body.has("round")).append('\\n')
                        append("round نوعه: ").append(if (body.isNull("round")) "null" else body.opt("round")?.javaClass?.simpleName ?: "غير معروف").append('\\n')
                        append("مفاتيح الاستجابة: ").append(body.keys().asSequence().toList().joinToString(", ")).append('\\n')
                        append("الاستجابة الخام: ").append(rawResponse.take(1800))
                    }
                    if (round == null) {
                        roundId = null
                        roundStatus = "none"
                        roundEndsAt = null
                        expiryRefreshRequested = false
                        timerText.text = "--"
                        scoreText.text = "لا توجد جولة منشأة حالياً"
                        resultText.text = "تم تحميل ${foods.size} خياراً من السيرفر؛ بانتظار إنشاء الجولة."
                    } else {
                        roundId = round.optLong("id")
                        roundStatus = round.optString("status", "unknown")
                        val number = round.optLong("round_number")
                        val end = round.optString("ends_at")
                        roundEndsAt = end
                        expiryRefreshRequested = false
                        timerText.text = "الجولة #$number"
                        scoreText.text = "حالة الجولة: $roundStatus"
                        resultText.text = if (roundStatus == "open")
                            "الجولة مفتوحة • اختر الخضار وقيمة المشاركة ثم أكد الاختيار"
                        else "حالة الجولة على السيرفر: $roundStatus"
                    }
                    refreshButton.isEnabled = true
                    updateCountdown()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing) {
                        resultText.text = "تعذر تحميل اللعبة من السيرفر: ${e.message}"
                        debugText.text = "كاشف الأخطاء\\nالطلب: GET /api/games/vegetable/state\\nالاستثناء: ${e.javaClass.simpleName}\\nالرسالة: ${e.message}\\nالتفاصيل: ${e.stackTraceToString().take(1200)}"
                        refreshButton.isEnabled = true
                    }
                }
            }
        }
    }

    private fun selectOption(index: Int) {
        if (index !in foods.indices) return
        if (roundStatus != "open") {
            resultText.text = "لا يمكن الاختيار: الجولة غير مفتوحة حالياً"
            return
        }
        selected = index
        wheel.selectedIndex = index
        renderOptions()
        submitButton.isEnabled = !submittingChoice
        resultText.text = "تم تحديد " + foods[index] + " • قيمة المشاركة: " + selectedPoints
    }

    private fun renderPoints() {
        pointsRow.removeAllViews()
        listOf(2, 10, 100, 1000, 10000).forEach { points ->
            val b = Button(this).apply {
                text = points.toString(); isAllCaps = false; textSize = 11f
                setPadding(dp(2), 0, dp(2), 0)
                alpha = if (selectedPoints == points) 1f else .65f
                setOnClickListener { selectedPoints = points; renderPoints() }
            }
            pointsRow.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
    }

    private fun submitChoice() {
        val index = selected
        val token = authToken()
        if (index !in optionIds.indices || roundId == null || roundStatus != "open") { resultText.text = "اختر خضاراً من جولة مفتوحة أولاً"; return }
        if (token.isBlank()) { resultText.text = "انتهت جلسة الدخول. سجّل الدخول مجدداً."; return }
        if (submittingChoice) return
        val payload = JSONObject().put("option_id", optionIds[index]).put("points", selectedPoints).put("request_key", UUID.randomUUID().toString())
        submittingChoice = true; submitButton.isEnabled = false; refreshButton.isEnabled = false
        resultText.text = "جارٍ إرسال اختيارك إلى السيرفر…"
        io.execute {
            try {
                val response = AuthApi.post("/api/games/vegetable/choose", payload, token)
                val body = response.body
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    submittingChoice = false; refreshButton.isEnabled = true
                    if (response.status in 200..299 && body.optBoolean("success", false)) {
                        resultText.text = body.optString("message", "تم تسجيل اختيارك بنجاح")
                        submitButton.isEnabled = false
                        loadGameState()
                    } else {
                        resultText.text = body.optString("error", body.optString("message", "تعذر تسجيل الاختيار (HTTP " + response.status + ")"))
                        submitButton.isEnabled = selected >= 0 && roundStatus == "open"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { if (!isFinishing) {
                    submittingChoice = false; refreshButton.isEnabled = true
                    submitButton.isEnabled = selected >= 0 && roundStatus == "open"
                    resultText.text = "تعذر إرسال الاختيار: " + e.message
                } }
            }
        }
    }
    private fun parseRoundEndMillis(value: String): Long? {
        val text = value.trim()
        if (text.isEmpty()) return null
        // PostgreSQL/Node may serialize timestamps with Z, an explicit offset,
        // or as a SQL-style timestamp without a zone.
        return try {
            Instant.parse(text).toEpochMilli()
        } catch (_: Exception) {
            try {
                OffsetDateTime.parse(text).toInstant().toEpochMilli()
            } catch (_: Exception) {
                try {
                    LocalDateTime.parse(text.replace(' ', 'T'))
                        .toInstant(ZoneOffset.UTC).toEpochMilli()
                } catch (_: Exception) {
                    text.toLongOrNull()?.let { if (it < 10_000_000_000L) it * 1000L else it }
                }
            }
        }
    }

    private fun updateCountdown() {
        val end = roundEndsAt
        if (roundStatus != "open") {
            timerText.text = "الجولة: $roundStatus"
            return
        }
        if (end.isNullOrBlank()) {
            timerText.text = "بانتظار وقت الجولة"
            return
        }
        val endMillis = parseRoundEndMillis(end)
        if (endMillis == null) {
            timerText.text = "تعذر قراءة وقت الجولة"
            return
        }
        val remaining = (endMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val seconds = (remaining + 999L) / 1000L
        timerText.text = "الوقت المتبقي: " + seconds + " ثانية"
        if (remaining == 0L && !expiryRefreshRequested) {
            expiryRefreshRequested = true
            timerText.text = "انتهت الجولة"
            mainHandler.postDelayed({ if (!isFinishing) loadGameState() }, 900L)
        } else if (remaining > 0L) {
            mainHandler.postDelayed({ if (!isFinishing) updateCountdown() }, 250L)
        }
    }

    private fun renderOptions() {
        options.removeAllViews()
        foods.forEachIndexed { index, food ->
            val b = Button(this).apply {
                text = "$food  ×${multipliers.getOrElse(index) { 1 }}"
                isAllCaps = false
                textSize = 13f
                setTextColor(Color.rgb(48, 39, 68))
                alpha = if (selected == index) 1f else .82f
                setOnClickListener { selectOption(index) }
            }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(52)
                columnSpec = GridLayout.spec(index % 2, 1f)
                rowSpec = GridLayout.spec(index / 2)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            options.addView(b, params)
        }
        wheel.invalidate()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }

    private inner class FoodWheelView : View(this@GreedyGameActivity) {
        var selectedIndex = -1
            set(value) { field = value; invalidate() }
        var onOptionTapped: ((Int) -> Unit)? = null
        private val colors = intArrayOf(
            0xFFFFD166.toInt(), 0xFFEF8354.toInt(), 0xFF8ECF88.toInt(), 0xFF72C5D8.toInt(),
            0xFFB69AE8.toInt(), 0xFFFF9FBA.toInt(), 0xFF9AC7A5.toInt(), 0xFFFFB45C.toInt()
        )
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bounds = RectF()
        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_UP) {
                val dx = event.x - width / 2f
                val dy = event.y - height / 2f
                val radius = minOf(width, height) * .47f
                if (dx * dx + dy * dy <= radius * radius && foods.isNotEmpty()) {
                    val angle = (Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 450.0) % 360.0
                    val count = foods.size.coerceAtMost(8)
                    val index = (angle / (360.0 / count)).toInt().coerceIn(0, count - 1)
                    performClick()
                    onOptionTapped?.invoke(index)
                }
                return true
            }
            return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val side = minOf(width, height).toFloat()
            val pad = dp(9).toFloat()
            bounds.set((width-side)/2+pad, (height-side)/2+pad, (width+side)/2-pad, (height+side)/2-pad)
            val count = foods.size.coerceAtMost(8)
            if (count == 0) {
                paint.color = Color.LTGRAY
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(3).toFloat()
                canvas.drawCircle(bounds.centerX(), bounds.centerY(), side * .40f, paint)
                paint.style = Paint.Style.FILL
                paint.color = Color.rgb(61, 43, 111)
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = dp(14).toFloat()
                canvas.drawText("بانتظار بيانات السيرفر", bounds.centerX(), bounds.centerY(), paint)
                return
            }
            for (i in 0 until count) {
                val sweep = 360f / count
                paint.color = colors[i % colors.size]
                paint.style = Paint.Style.FILL
                canvas.drawArc(bounds, i*sweep-90f, sweep, true, paint)
                paint.color = Color.WHITE
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(2).toFloat()
                canvas.drawArc(bounds, i*sweep-90f, sweep, true, paint)
                val angle = Math.toRadians((i*sweep + sweep/2.0 - 90.0))
                val cx = bounds.centerX() + kotlin.math.cos(angle).toFloat() * side * .30f
                val cy = bounds.centerY() + kotlin.math.sin(angle).toFloat() * side * .30f
                paint.style = Paint.Style.FILL
                paint.color = Color.rgb(45, 37, 58)
                paint.textAlign = Paint.Align.CENTER
                paint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                paint.textSize = dp(9).toFloat()
                val title = foods[i].take(10)
                canvas.drawText(title, cx, cy, paint)
            }
            paint.color = Color.WHITE
            paint.style = Paint.Style.FILL
            canvas.drawCircle(bounds.centerX(), bounds.centerY(), side*.105f, paint)
            paint.color = Color.rgb(61, 43, 111)
            paint.textSize = dp(13).toFloat()
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText("BAK", bounds.centerX(), bounds.centerY()+dp(5), paint)
        }
    }
}
