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
    private val ink = Color.rgb(30, 33, 46)
    private val panel = Color.rgb(42, 46, 59)
    private val line = Color.rgb(54, 45, 82)
    private val gold = Color.rgb(244, 223, 184)
    private val goldDark = Color.rgb(201, 146, 55)
    private val muted = Color.rgb(165, 154, 140)
    private val green = Color.rgb(95, 224, 170)
    // لون خاص لكل مستوى من 1 إلى 7
    private val accents = intArrayOf(0xffc08560.toInt(), 0xff3fae84.toInt(), 0xff5a86d6.toInt(), 0xffd9ad55.toInt(), 0xffd0414f.toInt(), 0xffe58a2e.toInt(), 0xff3fb8e8.toInt())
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

    // الأيقونة، أقل مستوى يفتح الميزة، الاسم
    private val perks = listOf(
        Triple(2, 1, "أيقونة SVIP"),
        Triple(1, 2, "براويز مميزة"),
        Triple(0, 1, "مؤثرات الدخول"),
        Triple(5, 1, "احصل/ي على هذه السيارة"),
        Triple(4, 1, "مزيد من الأصدقاء"),
        Triple(3, 1, "المتابعة"),
        Triple(8, 2, "فقاعة حصرية"),
        Triple(17, 2, "تعليق متحرك"),
        Triple(18, 3, "إخفاء الدولة/المنطقة ووقت الاتصال"),
        Triple(19, 3, "هدايا حصرية"),
        Triple(11, 3, "منع التعرض للطرد"),
        Triple(12, 3, "الحماية من الكتم"),
        Triple(20, 4, "مخفي"),
        Triple(21, 4, "إخفاء سجل المشاهدة"),
        Triple(22, 4, "اسم مستعار ملون"),
        Triple(23, 5, "معرّف اللون"),
        Triple(24, 5, "صورة رمزية ديناميكية"),
        Triple(25, 5, "إزالة المستخدمين"),
        Triple(26, 5, "إيموجي حصرية"),
        Triple(15, 6, "لا تتبع"),
        Triple(7, 6, "تأثير الكتابة الملون"),
        Triple(5, 6, "لا يمكن إخفاء تأثيرات الدخولية"),
        Triple(8, 6, "تأثير تزيين الملف الشخصي"),
        Triple(8, 7, "اسم مستعار ملون متحرك"),
        Triple(27, 7, "صورة غلاف متحرك"),
        Triple(2, 7, "تأثير تزيين البروفيل"),
        Triple(28, 5, "فك الحظر"),
        Triple(29, 5, "ترند")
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
        root = column().apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setOnApplyWindowInsetsListener { v, i ->
                v.setPadding(0, i.systemWindowInsetTop, 0, i.systemWindowInsetBottom); i
            }
        }
        val header = row().apply { setPadding(dp(12), dp(8), dp(12), dp(4)) }
        memberButton = text("عضويتي", 12f, gold, true).apply {
            gravity = Gravity.CENTER
            background = box(alpha(Color.BLACK, 90), stroke = alpha(gold, 90), radius = 20)
            setPadding(dp(12), 0, dp(12), 0)
            visibility = View.GONE
            setOnClickListener { startActivity(Intent(this@SvipActivity, SvipMemberActivity::class.java)) }
        }
        header.addView(memberButton, lp(-2, dp(34)))
        balanceView = text("—", 12f, Color.WHITE, true)
        header.addView(row().apply {
            visibility = View.GONE
            setPadding(dp(10), 0, dp(10), 0)
            addView(balanceView)
            addView(text(" 💎", 11f, Color.WHITE))
        }, lp(-2, dp(34)).apply { leftMargin = dp(8) })
        header.addView(text("SVIP", 18f, Color.WHITE, true).apply { gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL }, lp(0, dp(44), 1f))
        header.addView(text("›", 30f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            contentDescription = "رجوع"
            setOnClickListener { finish() }
        }, lp(dp(36), dp(44)))
        root.addView(header)

        tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        tabs = row().apply { setPadding(dp(10), dp(6), dp(10), dp(6)) }
        tabScroll.addView(tabs)
        root.addView(tabScroll, lp(-1, -2))

        val scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        page = column().apply { setPadding(0, 0, 0, 0) }
        scroll.addView(page)
        root.addView(scroll, lp(-1, 0, 1f))

        badge = BadgeView(this).apply { onPick = { select(it) } }
        page.addView(badge, lp(-1, (resources.displayMetrics.widthPixels - dp(20)) * 230 / 360))

        val section = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = object : android.graphics.drawable.Drawable() {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = panel }
                override fun draw(c: Canvas) {
                    val w = bounds.width().toFloat(); val top = dp(36).toFloat()
                    c.drawPath(Path().apply {
                        moveTo(0f, top); quadTo(w / 2, -top, w, top)
                        lineTo(w, bounds.height().toFloat()); lineTo(0f, bounds.height().toFloat()); close()
                    }, paint)
                }
                override fun setAlpha(a: Int) { paint.alpha = a }
                override fun setColorFilter(f: android.graphics.ColorFilter?) { paint.colorFilter = f }
                @Deprecated("Deprecated in Java")
                override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
            setPadding(0, dp(14), 0, dp(4))
        }
        section.addView(text("───  ◆  ───", 10f, gold).apply { gravity = Gravity.CENTER })
        section.addView(text("الامتيازات", 16f, gold, true).apply { gravity = Gravity.CENTER })
        unlockedView = text("", 11f, muted).apply { gravity = Gravity.CENTER }
        unlockedView.visibility = View.GONE
        section.addView(unlockedView)

        val elite = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = box(alpha(Color.WHITE, 8), radius = 14, stroke = alpha(gold, 90))
            setPadding(dp(12), 0, dp(12), dp(14))
            setOnClickListener { showEliteInfo() }
        }
        elite.addView(text("امتيازات النخبة", 13f, Color.rgb(70, 44, 14), true).apply {
            gravity = Gravity.CENTER
            background = box(Color.rgb(255, 236, 200), Color.rgb(224, 170, 110), radius = 10)
        }, lp(dp(170), dp(30)))
        elite.addView(IconView(this, 16, muted).apply {
            background = box(Color.TRANSPARENT, radius = 32, stroke = alpha(Color.WHITE, 45))
        }, lp(dp(64), dp(64)).apply { topMargin = dp(14) })
        elite.addView(text("دخول الغرفة كرجل غامض  ⓘ", 12f, muted).apply { gravity = Gravity.CENTER }, lp(-1, -2).apply { topMargin = dp(10) })
        section.addView(elite, lp(-1, -2).apply { leftMargin = dp(16); rightMargin = dp(16); topMargin = dp(8); bottomMargin = dp(18) })

        perksGrid = column()
        section.addView(perksGrid, lp(-1, -2))
        page.addView(section, lp(-1, -2))

        page.addView(text("مدة العضوية 30 يوماً. يتم التحقق من السعر والرصيد وتنفيذ الاشتراك من خادم BAK LIVE.", 11f, muted).apply {
            gravity = Gravity.CENTER
        }, lp(-1, -2).apply { topMargin = dp(14) })

        val bottom = row().apply {
            background = box(panel, radius = 0)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        buyButton = goldButton("شراء").apply { background = box(gold, radius = 26); setOnClickListener { confirmPurchase() } }
        bottom.addView(buyButton, lp(dp(132), dp(46)))
        val priceCol = column()
        bottomPrice = text("—", 20f, gold, true).apply { gravity = Gravity.RIGHT }
        priceCol.addView(bottomPrice)
        bottomState = text("جارٍ تحميل الباقات…", 11f, muted).apply { gravity = Gravity.RIGHT }
        priceCol.addView(bottomState)
        bottom.addView(priceCol, lp(0, -2, 1f).apply { leftMargin = dp(12) })
        root.addView(bottom)
        paintBackground()
        setContentView(root)
    }

    private fun paintBackground() {
        root.background = box(ink, radius = 0)
        window.statusBarColor = ink
    }

    private fun renderTabs() {
        tabs.removeAllViews()
        val width = (resources.displayMetrics.widthPixels - dp(20)) / packages.size.coerceAtLeast(1)
        packages.sortedByDescending { it.level }.forEach { p ->
            val on = p.level == selected
            val chip = text("SVIP${p.level}\n" + if (on) "▬" else " ", 14f, if (on) gold else muted, on).apply {
                gravity = Gravity.CENTER
                setOnClickListener { select(p.level) }
            }
            tabs.addView(chip, lp(width - dp(4), dp(44)).apply { marginStart = dp(2); marginEnd = dp(2) })
        }
    }

    private fun select(level: Int) {
        if (packages.none { it.level == level }) return
        if (level == selected) return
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
        badge.owned = owned
        badge.expiry = expiresAt
        badge.level = selected
        badge.invalidate()
        balanceView.text = fmt(balance)
        memberButton.visibility = if (owned > 0) View.VISIBLE else View.GONE
        unlockedView.text = "${perks.count { selected >= it.second }} من ${perks.size}"
        perksGrid.removeAllViews()
        perks.chunked(3).forEach { items ->
            val r = LinearLayout(this)
            repeat(3 - items.size) { r.addView(View(this), lp(0, 1, 1f)) }
            items.reversed().forEach { (kind, need, title) ->
                val active = selected >= need
                val label = if (title == "المتابعة") "المتابعة *${100 + selected * 40}%" else title
                val cell = column().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setOnClickListener { showSheet(label, if (active) "متاحة ضمن SVIP $selected" else "تُفتح ابتداءً من SVIP $need") }
                }
                cell.addView(IconView(this, kind, if (active) gold else Color.rgb(102, 107, 128)).apply {
                    background = box(Color.TRANSPARENT, radius = 33, stroke = alpha(Color.WHITE, 30))
                }, lp(dp(66), dp(66)))
                cell.addView(text(label, 12f, muted).apply { gravity = Gravity.CENTER_HORIZONTAL }, lp(-1, -2).apply { topMargin = dp(10) })
                r.addView(cell, lp(0, -2, 1f))
            }
            perksGrid.addView(r, lp(-1, -2).apply { bottomMargin = dp(22) })
        }
        bottomPrice.text = "${fmt(p.price)} 💎/30 يوم"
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
        sheet.addView(text(message, 14f, Color.WHITE).apply { setLineSpacing(0f, 1.3f); gravity = Gravity.RIGHT }, lp(-1, -2).apply { topMargin = dp(14) })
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
            set(v) {
                if (v == field) return
                field = v
                slideTo(v.toFloat())
            }
        var owned = 0
        var expiry = ""
        var onPick: (Int) -> Unit = {}
        private var pos = 1f
        private var downX = 0f
        private var downPos = 1f
        private var slider: ValueAnimator? = null
        private fun slideTo(target: Float) {
            slider?.cancel()
            slider = ValueAnimator.ofFloat(pos, target).apply {
                duration = 320
                interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener { pos = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN -> downX = e.x
                android.view.MotionEvent.ACTION_UP -> {
                    val dx = e.x - downX
                    if (kotlin.math.abs(dx) > width / 8) onPick((level + if (dx > 0) 1 else -1).coerceIn(1, 7))
                }
            }
            return true
        }
        private var phase = 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3600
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

        private fun fill(c: Canvas, path: Path, top: Int, bottom: Int, y0: Float, y1: Float) {
            p.style = Paint.Style.FILL; p.color = Color.WHITE
            p.shader = LinearGradient(0f, y0, 0f, y1, top, bottom, Shader.TileMode.CLAMP)
            c.drawPath(path, p)
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f; p.color = 0xccfff4d6.toInt()
            c.drawPath(path, p)
        }

        override fun onDraw(canvas: Canvas) {
            val i = (level - 1).coerceIn(0, 6)
            val main = longArrayOf(0xffc08560, 0xff3fae84, 0xff5a86d6, 0xffd9ad55, 0xffd0414f, 0xffe58a2e, 0xff3fb8e8)[i].toInt()
            val dark = longArrayOf(0xff5a3320, 0xff0f4a37, 0xff1d3266, 0xff6b4a12, 0xff5c0d18, 0xff6e3408, 0xff0b3f63)[i].toInt()
            val metal = if (level >= 4) 0xffffe6ae.toInt() else 0xffe8ecf2.toInt()
            val metalDark = if (level >= 4) 0xff9c712c.toInt() else 0xff737c8c.toInt()
            val s = width / 360f
            canvas.save()
            canvas.scale(s, s)

            p.style = Paint.Style.FILL; p.shader = null; p.color = 0x22000000
            canvas.drawPath(poly(0f, 0f, 70f, 0f, 180f, 180f, 290f, 0f, 360f, 0f, 180f, 270f), p)
            canvas.save()
            canvas.translate(180f, 6f)
            canvas.save()
            canvas.translate(0f, kotlin.math.sin(phase * 2 * Math.PI).toFloat() * 4f)
            val id = resources.getIdentifier("svip_badge_$level", "drawable", context.packageName)
            val art = if (id != 0) context.getDrawable(id) else null
            if (art != null) {
                art.setBounds(-90, 10, 90, 190)
                art.draw(canvas)
            } else {
                // أجنحة تزيد مع المستوى
                val wings = 1 + i / 2
                for (x in floatArrayOf(-1f, 1f)) {
                    val w = 100f + wings * 6f
                    fill(canvas, poly(x * 40f, 75f, x * (w - 20f), 28f, x * w, 42f, x * (w - 8f), 110f,
                        x * (w - 24f), 92f, x * (w - 34f), 128f, x * 72f, 108f, x * 60f, 140f, x * 40f, 120f), main, dark, 28f, 140f)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = metal
                    for (end in arrayOf(floatArrayOf(w - 8f, 110f), floatArrayOf(w - 34f, 128f)))
                        canvas.drawLine(x * (w - 20f), 28f, x * end[0], end[1], p)
                }
                // تاج من المستوى الرابع
                if (level >= 4) fill(canvas, poly(-40f, 48f, -46f, 8f, -20f, 27f, 0f, -2f, 20f, 27f, 46f, 8f, 40f, 48f), metal, metalDark, 0f, 48f)
                // الدرع
                fill(canvas, poly(0f, 30f, 66f, 54f, 58f, 128f, 0f, 180f, -58f, 128f, -66f, 54f), metal, metalDark, 30f, 180f)
                fill(canvas, poly(0f, 44f, 52f, 63f, 46f, 122f, 0f, 163f, -46f, 122f, -52f, 63f), main, dark, 44f, 163f)
                for (x in floatArrayOf(-1f, 1f)) {
                    // القرون
                    fill(canvas, poly(x * 13f, 76f, x * 30f, 55f, x * 46f, 38f, x * 39f, 64f, x * 27f, 84f), Color.WHITE, metal, 38f, 84f)
                    // أشواك الخد
                    fill(canvas, poly(x * 24f, 92f, x * 44f, 84f, x * 34f, 102f, x * 43f, 111f, x * 22f, 116f), metal, metalDark, 84f, 116f)
                }
                // الرأس
                fill(canvas, poly(0f, 66f, 14f, 76f, 28f, 84f, 25f, 110f, 14f, 120f, 13f, 140f, 0f, 150f,
                    -13f, 140f, -14f, 120f, -25f, 110f, -28f, 84f, -14f, 76f), metal, metalDark, 66f, 150f)
                fill(canvas, poly(0f, 70f, 7f, 88f, 5f, 122f, 0f, 130f, -5f, 122f, -7f, 88f), Color.WHITE, metal, 70f, 130f)
                for (x in floatArrayOf(-1f, 1f)) {
                    // العيون والأنف والأنياب
                    p.style = Paint.Style.FILL; p.color = 0xffff3b2f.toInt()
                    p.setShadowLayer(7f, 0f, 0f, 0xffff6a00.toInt())
                    canvas.drawPath(poly(x * 8f, 100f, x * 22f, 91f, x * 19f, 101f, x * 11f, 105f), p)
                    p.clearShadowLayer(); p.color = dark
                    canvas.drawPath(poly(x * 3f, 133f, x * 9f, 130f, x * 7f, 137f), p)
                    p.color = Color.WHITE
                    canvas.drawPath(poly(x * 11f, 140f, x * 6f, 143f, x * 8f, 156f), p)
                }
            }
            canvas.restore()

            canvas.restore()

            // شريط اسم المستوى
            fill(canvas, poly(112f, 184f, 248f, 184f, 236f, 198f, 248f, 212f, 112f, 212f, 124f, 198f), main, dark, 184f, 212f)
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 17f; p.color = Color.WHITE
            canvas.drawText("SVIP$level", 180f, 204f, p)
            canvas.restore()
        }
    }

    private class IconView(context: android.content.Context, val kind: Int, val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.7f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(c: Canvas) {
            p.color = color
            val s = width * .56f / 24f
            c.translate((width - 24 * s) / 2, (height - 24 * s) / 2)
            c.scale(s, s)
            fun path(vararg v: Float, close: Boolean = false) {
                val q = Path(); q.moveTo(v[0], v[1])
                for (i in 2 until v.size step 2) q.lineTo(v[i], v[i + 1])
                if (close) q.close()
                c.drawPath(q, p)
            }
            fun circle(x: Float, y: Float, r: Float) = c.drawCircle(x, y, r, p)
            fun rect(l: Float, t: Float, r: Float, b: Float) = c.drawRoundRect(l, t, r, b, 3f, 3f, p)
            when (kind) {
                0 -> { path(14f, 2f, 5f, 13f, 11f, 13f, 9f, 22f, 19f, 10f, 13f, 10f, close = true) }
                1 -> { circle(12f, 12f, 10f); circle(12f, 12f, 6f) }
                2 -> { path(3f, 8f, 8f, 12f, 12f, 4f, 16f, 12f, 21f, 8f, 19f, 19f, 5f, 19f, close = true) }
                3 -> { val h = Path(); h.moveTo(12f, 21f); h.cubicTo(-4f, 11f, 5f, -1f, 12f, 7f); h.cubicTo(19f, -1f, 28f, 11f, 12f, 21f); c.drawPath(h, p) }
                4 -> { circle(9f, 8f, 4f); c.drawArc(2f, 14f, 16f, 28f, 180f, 180f, false, p); path(18f, 6f, 18f, 12f); path(15f, 9f, 21f, 9f) }
                5 -> { path(3f, 17f, 3f, 12f, 6f, 6f, 18f, 6f, 21f, 12f, 21f, 17f, close = true); path(3f, 12f, 21f, 12f); circle(7f, 18f, 2f); circle(17f, 18f, 2f) }
                6 -> { c.drawArc(4f, 3f, 20f, 21f, 180f, 180f, false, p); rect(3f, 12f, 8f, 20f); rect(16f, 12f, 21f, 20f) }
                7 -> { rect(3f, 4f, 21f, 17f); path(7f, 17f, 6f, 21f, 12f, 17f); path(8f, 11f, 16f, 11f) }
                8 -> { rect(2f, 5f, 22f, 19f); circle(8f, 11f, 2f); path(5f, 16f, 11f, 16f); path(14f, 10f, 19f, 10f); path(14f, 14f, 19f, 14f) }
                9 -> { circle(12f, 12f, 10f); circle(8f, 9f, 1.3f); circle(14f, 7f, 1.3f); circle(17f, 12f, 1.3f); circle(9f, 16f, 2f) }
                10 -> { path(3f, 9f, 8f, 9f, 19f, 4f, 19f, 19f, 8f, 14f, 3f, 14f, close = true); path(7f, 15f, 9f, 21f) }
                11 -> { path(12f, 2f, 20f, 5f, 19f, 15f, 12f, 22f, 5f, 15f, 4f, 5f, close = true); path(8f, 11f, 11f, 14f, 16f, 8f) }
                12 -> { path(3f, 9f, 7f, 9f, 13f, 4f, 13f, 20f, 7f, 15f, 3f, 15f, close = true); c.drawArc(10f, 7f, 20f, 17f, -55f, 110f, false, p) }
                13 -> { path(12f, 2f, 15f, 9f, 22f, 9f, 16.5f, 14f, 19f, 21f, 12f, 17f, 5f, 21f, 7.5f, 14f, 2f, 9f, 9f, 9f, close = true) }
                14 -> { path(3f, 21f, 3f, 5f, 7f, 8f, 7f, 11f, 10f, 11f, 12f, 3f, 14f, 11f, 17f, 11f, 17f, 8f, 21f, 5f, 21f, 21f, close = true); rect(10f, 15f, 14f, 21f) }
                16 -> { val m = Path(); m.moveTo(2f, 8f); m.cubicTo(7f, 5f, 9f, 9f, 12f, 9f); m.cubicTo(15f, 9f, 17f, 5f, 22f, 8f)
                    m.cubicTo(22f, 20f, 14f, 18f, 12f, 14f); m.cubicTo(10f, 18f, 2f, 20f, 2f, 8f); c.drawPath(m, p)
                    circle(7.5f, 11f, 1.5f); circle(16.5f, 11f, 1.5f) }
                17 -> { rect(2f, 6f, 17f, 18f); path(7f, 10f, 12f, 10f); path(9.5f, 10f, 9.5f, 15f); path(19f, 9f, 23f, 9f); path(19f, 14f, 22f, 14f) }
                18 -> { path(12f, 2f, 20f, 5f, 19f, 15f, 12f, 22f, 5f, 15f, 4f, 5f, close = true); rect(8f, 11f, 16f, 17f); c.drawArc(9f, 7f, 15f, 14f, 180f, 180f, false, p) }
                19 -> { rect(3f, 8f, 21f, 12f); rect(5f, 12f, 19f, 21f); path(12f, 8f, 12f, 21f); circle(9f, 5.5f, 2.5f); circle(15f, 5.5f, 2.5f) }
                20 -> { val e = Path(); e.moveTo(2f, 12f); e.quadTo(12f, 2f, 22f, 12f); e.quadTo(12f, 22f, 2f, 12f); c.drawPath(e, p); circle(12f, 12f, 3f); path(4f, 3f, 20f, 21f) }
                21 -> { rect(4f, 4f, 20f, 21f); path(8f, 10f, 16f, 10f); path(8f, 14f, 13f, 14f); path(2f, 2f, 7f, 7f); path(7f, 2f, 2f, 7f) }
                22 -> { circle(10f, 8f, 4f); c.drawArc(3f, 14f, 17f, 28f, 180f, 130f, false, p); path(14f, 21f, 15f, 18f, 20f, 13f, 22f, 15f, 17f, 20f, close = true) }
                23 -> { rect(2f, 6f, 22f, 18f); path(8f, 9f, 8f, 15f); path(12f, 9f, 12f, 15f, 15f, 15f, 17f, 12f, 15f, 9f, close = true) }
                24 -> { circle(12f, 12f, 10f); circle(12f, 9f, 3f); c.drawArc(6f, 14f, 18f, 24f, 200f, 140f, false, p) }
                25 -> { path(13f, 7f, 13f, 3f, 4f, 3f, 4f, 21f, 13f, 21f, 13f, 17f); path(9f, 12f, 21f, 12f); path(17f, 8f, 21f, 12f, 17f, 16f) }
                26 -> { circle(12f, 12f, 10f); circle(9f, 10f, .6f); circle(15f, 10f, .6f); c.drawArc(7f, 8f, 17f, 17f, 35f, 110f, false, p) }
                27 -> { rect(3f, 3f, 21f, 21f); circle(8.5f, 9f, 2f); path(3f, 18f, 9f, 13f, 13f, 16f, 17f, 12f, 21f, 15f) }
                28 -> { rect(5f, 11f, 19f, 21f); c.drawArc(8f, 3f, 16f, 13f, 180f, 180f, false, p); path(8f, 8f, 8f, 11f) }
                29 -> { path(3f, 18f, 9f, 11f, 13f, 14f, 21f, 5f); path(15f, 5f, 21f, 5f, 21f, 11f) }
                else -> { path(3f, 10f, 21f, 10f); path(7f, 10f, 8f, 4f, 16f, 4f, 17f, 10f); circle(7.5f, 16f, 3f); circle(16.5f, 16f, 3f); path(10.5f, 16f, 13.5f, 16f) }
            }
        }
    }
}