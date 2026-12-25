package com.mariam.live

import android.app.Activity
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/** Native SVIP page. No WebView/HTML startup cost. */
class SvipActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private val ink = Color.rgb(13, 10, 24)
    private val panel = Color.rgb(27, 22, 45)
    private val line = Color.rgb(54, 45, 82)
    private val gold = Color.rgb(246, 208, 122)
    private val goldDark = Color.rgb(201, 146, 55)
    private val muted = Color.rgb(154, 146, 180)
    private val green = Color.rgb(95, 224, 170)
    // لون خاص لكل مستوى من 1 إلى 7
    private val accents = intArrayOf(0xffb8713f.toInt(), 0xff4f86c6.toInt(), 0xff1f9e78.toInt(), 0xff3567e0.toInt(), 0xff8b45d6.toInt(), 0xffd13c86.toInt(), 0xffd62f45.toInt())
    private val accent get() = accents[(selected - 1).coerceIn(0, 6)]
    private lateinit var root: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var unlockedView: TextView
    private var token = ""
    private var balance = 0L
    private var owned = 0
    private var expiresAt = ""
    private var selected = 1
    private var loading = false
    private var packages = mutableListOf<SvipPackage>()
    private lateinit var page: LinearLayout
    private lateinit var tabs: LinearLayout
    private lateinit var badge: BadgeView
    private lateinit var perksGrid: LinearLayout
    private lateinit var bottomPrice: TextView
    private lateinit var bottomState: TextView
    private lateinit var balanceView: TextView
    private lateinit var buyButton: TextView
    private lateinit var memberButton: TextView

    private data class SvipPackage(val level: Int, val name: String, val price: Long, val active: Boolean)

    private val perks = listOf(
        Triple("🚀", 1, "مؤثرات الدخول"), Triple("🖼", 2, "براويز مميزة"), Triple("👑", 1, "شارة SVIP"),
        Triple("💗", 1, "المتابعة"), Triple("👥", 2, "مزيد من الأصدقاء"), Triple("🏎", 3, "سيارة مميزة"),
        Triple("🎧", 2, "دعم متخصص"), Triple("💬", 3, "فقاعات دردشة"), Triple("🎫", 3, "بطاقة تعريف مميزة"),
        Triple("🎨", 2, "ألوان دردشة مميزة"), Triple("📣", 4, "رسائل بارزة في الدردشة"), Triple("🛡", 3, "منع الطرد"),
        Triple("🔊", 3, "منع الكتم من التعليقات"), Triple("⭐", 6, "أولوية الظهور"), Triple("🏰", 6, "غرف SVIP حصرية")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = getSharedPreferences("MariamLive", MODE_PRIVATE).getString("token", "").orEmpty()
        if (token.isBlank()) {
            Toast.makeText(this, "يرجى تسجيل الدخول أولاً", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        window.navigationBarColor = ink
        window.decorView.systemUiVisibility = 0
        buildPage()
        applyCachedData()
        loadData()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun fmt(v: Long) = NumberFormat.getNumberInstance(Locale.US).format(v)
    private fun alpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    private fun box(vararg colors: Int, radius: Int = 18, stroke: Int = 0): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, if (colors.size == 1) intArrayOf(colors[0], colors[0]) else colors).apply {
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        }

    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun goldButton(label: String) = text(label, 15f, Color.rgb(58, 34, 4), true).apply {
        gravity = Gravity.CENTER
        background = box(Color.rgb(255, 232, 170), goldDark, radius = 26)
    }

    private fun buildPage() {
        root = column().apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val header = row().apply { setPadding(dp(12), dp(8), dp(12), dp(4)) }
        header.addView(text("‹", 32f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            contentDescription = "رجوع"
            setOnClickListener { finish() }
        }, lp(dp(40), dp(44)))
        header.addView(text("مركز SVIP", 19f, Color.WHITE, true), lp(0, -2, 1f))
        balanceView = text("—", 13f, Color.WHITE, true)
        val wallet = row().apply {
            background = box(alpha(Color.BLACK, 90), stroke = alpha(gold, 90), radius = 22)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            addView(text("💎 ", 12f, Color.WHITE))
            addView(balanceView)
        }
        header.addView(wallet)
        memberButton = text("👑", 18f, gold).apply {
            gravity = Gravity.CENTER
            contentDescription = "عضويتي"
            background = box(alpha(Color.BLACK, 90), stroke = alpha(gold, 90), radius = 22)
            visibility = View.GONE
            setOnClickListener { showSheet("عضويتي", if (owned > 0) "عضويتك الحالية SVIP $owned\n${if (expiresAt.isNotBlank()) "تنتهي بتاريخ $expiresAt" else "العضوية فعّالة"}" else "لا توجد عضوية SVIP فعّالة") }
        }
        header.addView(memberButton, lp(dp(38), dp(38)).apply { marginStart = dp(8) })
        root.addView(header)

        tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        tabs = row().apply { setPadding(dp(10), dp(6), dp(10), dp(6)) }
        tabScroll.addView(tabs)
        root.addView(tabScroll, lp(-1, -2))

        val scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        page = column().apply { setPadding(dp(14), 0, dp(14), dp(20)) }
        scroll.addView(page)
        root.addView(scroll, lp(-1, 0, 1f))

        badge = BadgeView(this).apply { setOnTouchListener(SwipeTouchListener { d -> select(selected + d) }) }
        page.addView(badge, lp(-1, dp(230)))

        val titleRow = row()
        titleRow.addView(text("امتيازاتك", 17f, Color.WHITE, true), lp(0, -2, 1f))
        unlockedView = text("", 12f, gold, true)
        titleRow.addView(unlockedView)
        page.addView(titleRow, lp(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(10) })

        perksGrid = column()
        page.addView(perksGrid)

        val elite = row().apply {
            background = box(Color.rgb(48, 33, 72), panel, stroke = alpha(gold, 110))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { showEliteInfo() }
        }
        elite.addView(text("🕶", 28f, Color.WHITE))
        val eliteText = column()
        eliteText.addView(text("دخول الرجل الغامض", 15f, gold, true))
        eliteText.addView(text("ادخل الغرف دون كشف اسمك، من SVIP 4", 12f, muted))
        elite.addView(eliteText, lp(0, -2, 1f).apply { marginStart = dp(12) })
        page.addView(elite, lp(-1, -2).apply { topMargin = dp(6) })

        page.addView(text("مدة العضوية 30 يوماً. يتم التحقق من السعر والرصيد وتنفيذ الاشتراك من خادم BAK LIVE.", 11f, muted).apply {
            gravity = Gravity.CENTER
        }, lp(-1, -2).apply { topMargin = dp(14) })

        val bottom = row().apply {
            background = box(panel, radius = 24, stroke = line)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        val priceCol = column()
        val priceLine = row()
        bottomPrice = text("—", 21f, gold, true)
        priceLine.addView(bottomPrice)
        priceLine.addView(text(" 💎 / 30 يوم", 11f, muted))
        priceCol.addView(priceLine)
        bottomState = text("جارٍ تحميل الباقات…", 11f, muted)
        priceCol.addView(bottomState)
        bottom.addView(priceCol, lp(0, -2, 1f))
        buyButton = goldButton("شراء").apply { setOnClickListener { confirmPurchase() } }
        bottom.addView(buyButton, lp(dp(130), dp(48)).apply { marginStart = dp(10) })
        root.addView(bottom)
        paintBackground()
        setContentView(root)
    }

    private fun paintBackground() {
        val top = Color.rgb(Color.red(accent) / 2, Color.green(accent) / 2, Color.blue(accent) / 2)
        root.background = box(top, ink, ink, radius = 0)
        window.statusBarColor = top
    }

    private fun renderTabs() {
        tabs.removeAllViews()
        var current: View? = null
        packages.forEach { p ->
            val on = p.level == selected
            val label = "SVIP ${p.level}" + if (p.level == owned) " ✓" else ""
            val t = if (on) goldButton(label) else text(label, 13f, muted).apply {
                gravity = Gravity.CENTER
                background = box(alpha(Color.BLACK, 70), radius = 22)
            }
            t.textSize = 13f
            t.setPadding(dp(18), 0, dp(18), 0)
            t.setOnClickListener { select(p.level) }
            tabs.addView(t, lp(-2, dp(38)).apply { marginStart = dp(4); marginEnd = dp(4) })
            if (on) current = t
        }
        current?.let { v -> tabScroll.post { tabScroll.smoothScrollTo(v.left - (tabScroll.width - v.width) / 2, 0) } }
    }

    private fun select(level: Int) {
        if (packages.none { it.level == level }) return
        selected = level
        render()
        renderTabs()
    }

    private fun render() {
        val p = packages.firstOrNull { it.level == selected }
        if (p == null) {
            buyButton.isEnabled = false
            return
        }
        paintBackground()
        badge.level = selected
        badge.invalidate()
        balanceView.text = fmt(balance)
        memberButton.visibility = if (owned > 0) View.VISIBLE else View.GONE
        unlockedView.text = "${perks.count { selected >= it.second }} من ${perks.size}"
        perksGrid.removeAllViews()
        perks.chunked(3).forEach { items ->
            val r = LinearLayout(this)
            items.forEach { (icon, need, name) ->
                val active = selected >= need
                val title = if (icon == "💗") "المتابعة *${selected * 100}%" else name
                val card = column().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(12), dp(4), dp(8))
                    background = if (active) box(alpha(accent, 85), panel, stroke = alpha(gold, 75))
                        else box(alpha(panel, 150), stroke = line)
                    setOnClickListener { showSheet(title, if (active) "متاح في SVIP $selected" else "يُفتح ابتداءً من SVIP $need") }
                }
                card.addView(text(icon, 24f, Color.WHITE).apply {
                    gravity = Gravity.CENTER
                    alpha = if (active) 1f else .3f
                    background = box(alpha(Color.WHITE, 30), alpha(Color.BLACK, 40), radius = 30, stroke = if (active) gold else line)
                }, lp(dp(52), dp(52)))
                card.addView(text(title, 11f, if (active) Color.WHITE else muted).apply {
                    gravity = Gravity.CENTER
                    maxLines = 2
                }, lp(-1, dp(36)).apply { topMargin = dp(6) })
                card.addView(text(if (active) "✓ مفعّل" else "🔒 SVIP $need", 9f, if (active) gold else muted))
                r.addView(card, lp(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
            }
            perksGrid.addView(r, lp(-1, -2).apply { bottomMargin = dp(8) })
        }
        bottomPrice.text = fmt(p.price)
        val date = if (owned == selected && expiresAt.isNotBlank()) {
            try {
                val d = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(expiresAt.take(19))
                d?.let { " حتى " + SimpleDateFormat("yyyy/MM/dd", Locale.US).format(it) }.orEmpty()
            } catch (_: Exception) { "" }
        } else ""
        bottomState.text = if (owned == selected) "عضويتك فعّالة$date" else "أنت لست SVIP $selected"
        bottomState.setTextColor(if (owned == selected) green else muted)
        buyButton.text = if (owned == selected) "تجديد" else "شراء"
        buyButton.isEnabled = p.active && p.price > 0
        buyButton.alpha = if (buyButton.isEnabled) 1f else .45f
    }

    private fun showSheet(title: String, message: String, action: String = "حسناً", enabled: Boolean = true, onAction: () -> Unit = {}) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val sheet = column().apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = box(Color.rgb(45, 35, 70), ink, radius = 26, stroke = alpha(gold, 100))
            setPadding(dp(22), dp(22), dp(22), dp(18))
        }
        sheet.addView(text(title, 18f, gold, true).apply { gravity = Gravity.CENTER })
        sheet.addView(text(message, 14f, Color.WHITE).apply { setLineSpacing(0f, 1.3f) }, lp(-1, -2).apply { topMargin = dp(14) })
        sheet.addView(goldButton(action).apply {
            isEnabled = enabled
            alpha = if (enabled) 1f else .4f
            setOnClickListener { dialog.dismiss(); onAction() }
        }, lp(-1, dp(48)).apply { topMargin = dp(18) })
        sheet.addView(text("إغلاق", 13f, muted).apply {
            gravity = Gravity.CENTER
            setOnClickListener { dialog.dismiss() }
        }, lp(-1, dp(40)))
        dialog.setContentView(sheet)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(-1, -2)
            setGravity(Gravity.BOTTOM)
        }
    }

    private fun confirmPurchase() {
        val p = packages.firstOrNull { it.level == selected } ?: run {
            toast("لم يتم تحميل باقات SVIP بعد"); return
        }
        val cashback = (p.price * 40) / 100
        val enough = balance >= p.price && p.active
        val action = if (owned == p.level) "تجديد" else "شراء"
        val message = buildString {
            append("رصيدك الحالي ${fmt(balance)} ماسة. كل ترقية تُحاسب بالسعر الكامل للمستوى الجديد وتبدأ مدة 30 يوماً جديدة.\n\n")
            append("سعر الباقة: ${fmt(p.price)} 💎\n")
            append("مردود المحفظة (40%): +${fmt(cashback)} 💎\n")
            append("الصافي بعد المردود: ${fmt(p.price - cashback)} 💎\n")
            append("رصيدك بعد الشراء: ${if (enough) fmt(balance - p.price + cashback) else "—"} 💎\n")
            append("مدة العضوية: 30 يوماً")
            if (!enough) append("\n\nرصيدك لا يكفي. تحتاج إلى ${fmt((p.price - balance).coerceAtLeast(0))} ماسة إضافية.")
        }
        showSheet("$action SVIP ${p.level}", message, "تأكيد ال$action", enough) { purchase(p.level) }
    }

    private fun showEliteInfo() = showSheet("امتيازات النخبة", "تبدأ من SVIP 4. عند دخولك الغرفة يظهر اسمك كرجل غامض بدل ظهور الإشعار المعتاد، فتدخل دون لفت الانتباه.")

    private fun purchase(level: Int) {
        buyButton.isEnabled = false
        io.execute {
            try {
                val result = AuthApi.post("/api/svip/purchase", JSONObject().put("level", level), token)
                if (result.status !in 200..299 || !result.body.optBoolean("success", false)) {
                    val message = result.body.optString("error", result.body.optString("message", "تعذر إتمام شراء SVIP"))
                    runOnUiThread { toast(message); render() }
                    return@execute
                }
                val message = result.body.optString("message", "تم تفعيل عضوية SVIP $level بنجاح")
                loadData(message)
            } catch (e: Exception) {
                runOnUiThread { toast(e.message ?: "تعذر الاتصال بالخادم"); render() }
            }
        }
    }

    private fun applyCachedData() {
        try {
            val cached = getSharedPreferences("SVIP_FAST_CACHE", MODE_PRIVATE).getString("page_data", null) ?: return
            applyData(JSONObject(cached))
        } catch (_: Exception) { }
    }

    private fun loadData(successMessage: String? = null) {
        if (loading && successMessage == null) return
        loading = true
        io.execute {
            try {
                val levelsFuture = CompletableFuture.supplyAsync { AuthApi.get("/api/svip/levels", token) }
                val meFuture = CompletableFuture.supplyAsync { AuthApi.get("/api/svip/me", token) }
                val walletFuture = CompletableFuture.supplyAsync { AuthApi.get("/api/wallet", token) }
                val levelsResult = levelsFuture.get()
                val meResult = meFuture.get()
                val walletResult = walletFuture.get()
                if (levelsResult.status !in 200..299 || !levelsResult.body.optBoolean("success", false))
                    throw IllegalStateException(levelsResult.body.optString("error", "تعذر تحميل مستويات SVIP"))
                if (meResult.status !in 200..299 || !meResult.body.optBoolean("success", false))
                    throw IllegalStateException(meResult.body.optString("error", "تعذر تحميل عضويتك الحالية"))
                if (walletResult.status !in 200..299)
                    throw IllegalStateException(walletResult.body.optString("error", "تعذر تحميل رصيد المحفظة"))
                val raw = levelsResult.body.optJSONArray("levels") ?: levelsResult.body.optJSONArray("packages") ?: JSONArray()
                val pkgs = JSONArray()
                for (i in 0 until raw.length()) {
                    val item = raw.optJSONObject(i) ?: continue
                    val level = item.optInt("level", item.optInt("vip_level", 0))
                    val price = item.optLong("price_coins", item.optLong("price_diamonds", item.optLong("price", 0)))
                    val active = item.optBoolean("active", true) && item.optBoolean("is_active", true) && price > 0
                    if (level in 1..7) pkgs.put(JSONObject().put("level", level).put("name", item.optString("name", "SVIP $level")).put("price", price).put("active", active))
                }
                val sub = meResult.body.optJSONObject("subscription") ?: JSONObject()
                val wallet = walletResult.body.optJSONObject("wallet") ?: walletResult.body
                val data = JSONObject()
                    .put("packages", pkgs)
                    .put("membership", JSONObject()
                        .put("vip_level", sub.optInt("level", 0))
                        .put("expires_at", sub.optString("expires_at", "")))
                    .put("balance", wallet.optLong("recharge_coins", 0))
                getSharedPreferences("SVIP_FAST_CACHE", MODE_PRIVATE).edit()
                    .putString("page_data", data.toString())
                    .putLong("saved_at", System.currentTimeMillis()).apply()
                runOnUiThread {
                    loading = false
                    if (!isFinishing && !isDestroyed) {
                        applyData(data)
                        if (!successMessage.isNullOrBlank()) toast(successMessage)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loading = false
                    if (!isFinishing && !isDestroyed) toast(e.message ?: "تعذر تحميل بيانات SVIP")
                }
            }
        }
    }

    private fun applyData(data: JSONObject) {
        val raw = data.optJSONArray("packages") ?: JSONArray()
        val next = mutableListOf<SvipPackage>()
        for (i in 0 until raw.length()) {
            val p = raw.optJSONObject(i) ?: continue
            val level = p.optInt("level", p.optInt("vip_level", 0))
            val price = p.optLong("price", p.optLong("price_diamonds", 0))
            if (level in 1..7 && price > 0) next.add(SvipPackage(level, p.optString("name", "SVIP $level"), price, p.optBoolean("active", true)))
        }
        packages = next.sortedBy { it.level }.toMutableList()
        balance = data.optLong("balance", 0)
        val membership = data.optJSONObject("membership") ?: JSONObject()
        owned = membership.optInt("vip_level", membership.optInt("level", 0))
        expiresAt = membership.optString("expires_at", "")
        if (packages.isNotEmpty()) {
            selected = if (packages.any { it.level == owned }) owned else if (packages.any { it.level == selected }) selected else packages.first().level
            renderTabs()
            render()
        } else {
            bottomState.text = "لا توجد مستويات SVIP متاحة حالياً"
            buyButton.isEnabled = false
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private inner class SwipeTouchListener(val onSwipe: (Int) -> Unit) : View.OnTouchListener {
        private var down = 0f
        override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN -> { down = e.x; return true }
                android.view.MotionEvent.ACTION_UP -> {
                    val dx = e.x - down
                    if (kotlin.math.abs(dx) > dp(45)) onSwipe(if (dx > 0) 1 else -1)
                    return true
                }
            }
            return true
        }
    }

    private class BadgeView(context: android.content.Context) : View(context) {
        var level = 1
        private var phase = 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val gems = intArrayOf(0xffff9a4a.toInt(), 0xff5ec8ff.toInt(), 0xff3ddc97.toInt(), 0xff4a7dff.toInt(), 0xffb36bff.toInt(), 0xffff5fa8.toInt(), 0xffff3b4a.toInt())
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 12000
            repeatCount = ValueAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
        }

        override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
        override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

        private fun poly(vararg v: Float) = Path().apply {
            moveTo(v[0], v[1])
            for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1])
            close()
        }

        private fun gradient(top: Int, bottom: Int) = LinearGradient(0f, -80f, 0f, 80f,
            intArrayOf(Color.WHITE, top, bottom), null, Shader.TileMode.CLAMP)

        override fun onDraw(canvas: Canvas) {
            val gem = gems[(level - 1).coerceIn(0, 6)]
            val gold = 0xfff6d07a.toInt()
            val dark = 0xff8a5a18.toInt()
            val s = minOf(width / 340f, height / 230f)
            canvas.save()
            canvas.translate(width / 2f, height / 2f)
            canvas.scale(s, s)
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(0f, 0f, 120f, (gem and 0x00ffffff) or 0x99000000.toInt(), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(0f, 0f, 120f, p)
            // أشعة دوارة خلف الشعار
            p.shader = RadialGradient(0f, 0f, 115f, 0x55ffffff, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.save()
            canvas.rotate(phase * 360f)
            repeat(12) { canvas.drawPath(poly(0f, 0f, -9f, -115f, 9f, -115f), p); canvas.rotate(30f) }
            canvas.restore()
            // الأجنحة: يزيد عدد الريش مع المستوى
            val feathers = 3 + level / 2
            p.shader = gradient(gold, dark)
            for (side in floatArrayOf(-1f, 1f)) {
                canvas.save()
                canvas.scale(side, 1f)
                for (i in 0 until feathers) {
                    val y = -38f + i * 16f
                    val x = 145f - i * 14f
                    canvas.drawPath(poly(35f, y + 4f, x, y - 18f, x - 18f, y + 3f, 38f, y + 19f), p)
                }
                canvas.restore()
            }
            canvas.drawPath(poly(0f, -68f, 60f, -34f, 60f, 34f, 0f, 76f, -60f, 34f, -60f, -34f), p)
            p.shader = gradient(gem, 0xff1a1030.toInt())
            canvas.drawPath(poly(0f, -57f, 50f, -28f, 50f, 29f, 0f, 64f, -50f, 29f, -50f, -28f), p)
            p.shader = gradient(gold, dark)
            canvas.drawPath(poly(-34f, -66f, -40f, -100f, -18f, -84f, 0f, -108f, 18f, -84f, 40f, -100f, 34f, -66f, 0f, -76f), p)
            p.shader = null
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            p.color = Color.WHITE
            p.textSize = 60f
            p.setShadowLayer(8f, 0f, 3f, Color.BLACK)
            canvas.drawText("$level", 0f, 20f, p)
            p.clearShadowLayer()
            p.color = gold
            canvas.drawRoundRect(-48f, 68f, 48f, 94f, 13f, 13f, p)
            p.color = 0xff3a2204.toInt()
            p.textSize = 17f
            canvas.drawText("SVIP $level", 0f, 87f, p)
            canvas.restore()
        }
    }
}