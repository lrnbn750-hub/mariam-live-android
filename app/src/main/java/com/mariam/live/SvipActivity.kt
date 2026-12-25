package com.mariam.live

import android.app.Activity
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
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
        Triple(1, 1, "براويز مميزة"),
        Triple(0, 1, "مؤثرات الدخول"),
        Triple(5, 1, "احصل/ي على هذه السيارة"),
        Triple(4, 1, "مزيد من الأصدقاء"),
        Triple(3, 1, "المتابعة"),
        Triple(8, 2, "فقاعة حصرية"),
        Triple(17, 2, "تعليق متحرك"),
        Triple(18, 3, "إخفاء الدولة/المنطقة والوقت عبر الإنترنت"),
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
        Triple(33, 6, "لا يمكن إخفاء تأثيرات الدخولية"),
        Triple(32, 6, "تأثير تزيين الملف الشخصي"),
        Triple(31, 7, "اسم مستعار ملون متحرك"),
        Triple(27, 7, "صورة غلاف متحرك"),
        Triple(30, 7, "تأثير تزيين البروفيل"),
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
        // الرأس: العنوان وسهم الرجوع على اليمين
        val header = row().apply { setPadding(dp(12), dp(4), dp(10), 0) }
        memberButton = text("مركز فك القيود", 10f, gold, true).apply {
            gravity = Gravity.CENTER
            background = box(Color.TRANSPARENT, stroke = alpha(gold, 90), radius = 20)
            setPadding(dp(10), 0, dp(10), 0)
            visibility = View.GONE
            setOnClickListener { startActivity(Intent(this@SvipActivity, SvipPointsActivity::class.java)) }
        }
        header.addView(memberButton, lp(-2, dp(24)))
        balanceView = text("—", 11f, Color.WHITE, true).apply { visibility = View.GONE }
        header.addView(balanceView)
        header.addView(text("SVIP", 15f, Color.WHITE, true).apply { gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL }, lp(0, dp(38), 1f))
        header.addView(text("›", 26f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            contentDescription = "رجوع"
            setOnClickListener { finish() }
        }, lp(dp(34), dp(38)).apply { leftMargin = dp(8) })
        root.addView(header)

        tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        tabs = row().apply { setPadding(dp(10), dp(4), dp(10), dp(4)) }
        tabScroll.addView(tabs)
        root.addView(tabScroll, lp(-1, -2))

        val scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        page = column()
        scroll.addView(page)
        root.addView(scroll, lp(-1, 0, 1f))

        badge = BadgeView(this).apply { onPick = { select(it) } }
        page.addView(badge, lp(-1, dp(148)))

        // لوحة الامتيازات بحافة علوية مقوسة
        val section = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = object : android.graphics.drawable.Drawable() {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                override fun draw(c: Canvas) {
                    val w = bounds.width().toFloat(); val top = dp(30).toFloat()
                    val arc = Path().apply { moveTo(0f, top); quadTo(w / 2, -top, w, top) }
                    paint.style = Paint.Style.FILL; paint.color = panel
                    c.drawPath(Path(arc).apply {
                        lineTo(w, bounds.height().toFloat()); lineTo(0f, bounds.height().toFloat()); close()
                    }, paint)
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1).toFloat(); paint.color = alpha(Color.WHITE, 28)
                    c.drawPath(arc, paint)
                }
                override fun setAlpha(a: Int) { paint.alpha = a }
                override fun setColorFilter(f: android.graphics.ColorFilter?) { paint.colorFilter = f }
                @Deprecated("Deprecated in Java")
                override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
            setPadding(0, dp(14), 0, dp(10))
        }
        section.addView(OrnamentView(this, gold), lp(dp(72), dp(8)))
        section.addView(text("الامتيازات", 12f, gold).apply { gravity = Gravity.CENTER }, lp(-1, -2).apply { topMargin = dp(3) })

        // صندوق امتيازات النخبة
        val elite = android.widget.FrameLayout(this).apply {
            background = box(alpha(Color.WHITE, 6), radius = 8, stroke = alpha(gold, 75))
            setOnClickListener { showEliteInfo() }
        }
        elite.addView(text("امتيازات النخبة", 10f, Color.rgb(70, 44, 14), true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, 0)
            background = RibbonDrawable(resources.displayMetrics.density)
        }, android.widget.FrameLayout.LayoutParams(dp(124), dp(24), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        elite.addView(text("?", 11f, gold, true).apply {
            gravity = Gravity.CENTER
            background = box(Color.TRANSPARENT, radius = 10, stroke = gold)
        }, android.widget.FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.LEFT).apply { leftMargin = dp(9); topMargin = dp(9) })
        elite.addView(IconView(this, 16, Color.rgb(150, 153, 165)),
            android.widget.FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(32) })
        elite.addView(text("دخول الغرفة كضيف غامض", 10.5f, muted).apply { gravity = Gravity.CENTER },
            android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(10) })
        section.addView(elite, lp(-1, dp(114)).apply { leftMargin = dp(16); rightMargin = dp(16); topMargin = dp(12); bottomMargin = dp(12) })

        perksGrid = column()
        section.addView(perksGrid, lp(-1, -2).apply { leftMargin = dp(4); rightMargin = dp(4) })
        page.addView(section, lp(-1, -2))

        // الشريط السفلي: شراء ثم إرسال على اليسار، والسعر على اليمين
        root.addView(View(this).apply { setBackgroundColor(alpha(Color.WHITE, 28)) }, lp(-1, dp(1)))
        val bottom = row().apply {
            setBackgroundColor(panel)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        buyButton = goldButton("شراء").apply {
            textSize = 11.5f
            background = box(gold, radius = 20)
            setOnClickListener { confirmPurchase() }
        }
        bottom.addView(buyButton, lp(dp(62), dp(28)))
        val sendButton = text("إرسال", 11.5f, gold, true).apply {
            gravity = Gravity.CENTER
            background = box(Color.TRANSPARENT, radius = 20, stroke = gold)
            setOnClickListener { showSheet("إرسال SVIP $selected", "إرسال العضوية لمستخدم آخر غير متوفر حالياً.") }
        }
        bottom.addView(sendButton, lp(dp(62), dp(28)).apply { leftMargin = dp(8) })
        val priceCol = column()
        bottomPrice = text("—", 14f, gold, true).apply {
            gravity = Gravity.RIGHT
            textDirection = View.TEXT_DIRECTION_RTL
        }
        priceCol.addView(bottomPrice, lp(-1, -2))
        bottomState = text("جارٍ تحميل الباقات…", 9.5f, muted).apply { gravity = Gravity.RIGHT }
        priceCol.addView(bottomState, lp(-1, -2))
        bottom.addView(priceCol, lp(0, -2, 1f).apply { leftMargin = dp(8) })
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
            val chip = column().apply {
                gravity = Gravity.CENTER
                setOnClickListener { select(p.level) }
            }
            chip.addView(text("SVIP${p.level}", 12f, if (on) gold else Color.rgb(112, 115, 128), on).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            }, lp(-2, -2))
            chip.addView(View(this).apply { background = box(if (on) gold else Color.TRANSPARENT, radius = 2) },
                lp(dp(7), dp(3)).apply { topMargin = dp(4) })
            tabs.addView(chip, lp(width, dp(34)))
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
        badge.level = selected
        balanceView.text = fmt(balance)
        memberButton.visibility = if (owned > 0) View.VISIBLE else View.GONE
        perksGrid.removeAllViews()
        perks.chunked(3).forEach { items ->
            val r = LinearLayout(this)
            repeat(3 - items.size) { r.addView(View(this), lp(0, 1, 1f)) }
            items.reversed().forEach { (kind, need, title) ->
                val active = selected >= need
                val label = when (title) {
                    "المتابعة" -> "المتابعة *${100 + selected * 40}%"
                    "أيقونة SVIP" -> "أيقونة SVIP$selected"
                    else -> title
                }
                val cell = column().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(3), 0, dp(3), 0)
                    setOnClickListener { showSheet(label, if (active) "متاحة ضمن SVIP $selected" else "تُفتح ابتداءً من SVIP $need") }
                }
                cell.addView(IconView(this, kind, if (active) gold else Color.rgb(102, 107, 128)), lp(dp(52), dp(52)))
                cell.addView(text(label, 10f, if (active) muted else Color.rgb(112, 115, 134)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }, lp(-1, -2).apply { topMargin = dp(6) })
                r.addView(cell, lp(0, -2, 1f))
            }
            perksGrid.addView(r, lp(-1, -2).apply { bottomMargin = dp(14) })
        }
        bottomPrice.text = android.text.SpannableString("${fmt(p.price)} 💎/30 يوم").apply {
            setSpan(android.text.style.ForegroundColorSpan(Color.rgb(112, 115, 128)), indexOf('/'), length, 0)
        }
        val date = if (owned == selected && expiresAt.isNotBlank()) {
            try {
                val d = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(expiresAt.take(19))
                d?.let { " حتى " + SimpleDateFormat("yyyy/MM/dd", Locale.US).format(it) }.orEmpty()
            } catch (_: Exception) { "" }
        } else ""
        bottomState.text = if (owned == selected) "عضويتك فعّالة$date" else "أنت لست SVIP$selected"
        bottomState.setTextColor(if (owned == selected) green else Color.rgb(112, 115, 128))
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

    private fun showEliteInfo() = showSheet("امتيازات النخبة", "تبدأ من SVIP 4. عند دخولك الغرفة يظهر اسمك كضيف غامض بدل ظهور الإشعار المعتاد، فتدخل دون لفت الانتباه.")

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

    /** الخط المزخرف فوق عنوان الامتيازات */
    private class OrnamentView(context: android.content.Context, private val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val cy = height / 2f; val d = height / 2.4f
            p.color = Color.WHITE
            p.shader = LinearGradient(0f, 0f, w / 2, 0f, Color.TRANSPARENT, color, Shader.TileMode.MIRROR)
            c.drawRect(0f, cy - height / 16f, w / 2 - d * 1.8f, cy + height / 16f, p)
            c.drawRect(w / 2 + d * 1.8f, cy - height / 16f, w, cy + height / 16f, p)
            p.shader = null; p.color = color
            c.drawPath(Path().apply {
                moveTo(w / 2, cy - d); lineTo(w / 2 + d, cy); lineTo(w / 2, cy + d); lineTo(w / 2 - d, cy); close()
            }, p)
        }
    }

    /** شريط "امتيازات النخبة" المعلق أعلى الصندوق */
    private class RibbonDrawable(private val density: Float) : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) {
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); val k = 4 * density
            val shape = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - h * .7f, h - k)
                lineTo(w / 2 + k * 2, h - k); lineTo(w / 2, h); lineTo(w / 2 - k * 2, h - k)
                lineTo(h * .7f, h - k); close()
            }
            p.shader = LinearGradient(0f, 0f, 0f, h, Color.rgb(255, 238, 205), Color.rgb(222, 166, 104), Shader.TileMode.CLAMP)
            c.drawPath(shape, p)
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: android.graphics.ColorFilter?) { p.colorFilter = f }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    /** شارة المستوى: تنين بجناحين، أو صورة svip_badge_N إن وجدت في drawable */
    private class BadgeView(context: android.content.Context) : View(context) {
        var level = 1
            set(v) { if (v != field) { field = v; loadArt(); invalidate() } }
        var onPick: (Int) -> Unit = {}
        private var downX = 0f
        private var phase = 0f
        private var art: android.graphics.drawable.Drawable? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3600
            repeatCount = ValueAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
        }

        init { loadArt() }

        private fun loadArt() {
            val id = resources.getIdentifier("svip_badge_$level", "drawable", context.packageName)
            art = if (id != 0) context.getDrawable(id) else null
        }

        override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
        override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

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
            val main = longArrayOf(0xffc0563c, 0xff3fae84, 0xff5a86d6, 0xffd9ad55, 0xffd0414f, 0xffe58a2e, 0xff3fb8e8)[i].toInt()
            val dark = longArrayOf(0xff5a1f14, 0xff0f4a37, 0xff1d3266, 0xff6b4a12, 0xff5c0d18, 0xff6e3408, 0xff0b3f63)[i].toInt()
            val metal = 0xffffe6ae.toInt()
            val metalDark = 0xff9c712c.toInt()
            val w = width.toFloat(); val h = height.toFloat()

            // الخطوط المائلة في الخلفية
            p.shader = null; p.style = Paint.Style.FILL; p.color = 0x24000000
            canvas.drawPath(poly(0f, 0f, w * .2f, 0f, w * .62f, h, w * .42f, h), p)
            canvas.drawPath(poly(w, 0f, w * .8f, 0f, w * .38f, h, w * .58f, h), p)
            p.style = Paint.Style.STROKE; p.strokeWidth = h / 220f; p.color = 0x30f4dfb8
            canvas.drawLine(w * .07f, h * .14f, w * .3f, h * .72f, p)
            canvas.drawLine(w * .93f, h * .14f, w * .7f, h * .72f, p)

            // الشارة مرسومة على لوحة 200×200
            val s = h * .76f / 200f
            canvas.save()
            canvas.translate(w / 2, h * .08f + kotlin.math.sin(phase * 2 * Math.PI).toFloat() * h * .012f)
            canvas.scale(s, s)

            p.style = Paint.Style.FILL
            for (n in 0 until 22) {
                val a = n * 2.39996f
                val r = 70f + (n * 17 % 38)
                val glow = ((kotlin.math.sin((phase + n / 22f) * 2 * Math.PI) + 1) * 70).toInt() + 30
                p.color = Color.argb(glow, 255, 224, 150)
                canvas.drawCircle(kotlin.math.cos(a) * r, 100f + kotlin.math.sin(a) * r * .9f, 1.2f + n % 3, p)
            }

            val image = art
            if (image != null) {
                image.setBounds(-100, 0, 100, 200)
                image.draw(canvas)
            } else {
                for (x in floatArrayOf(-1f, 1f)) {
                    // جناح التنين
                    fill(canvas, poly(x * 30f, 78f, x * 58f, 36f, x * 112f, 8f, x * 100f, 52f, x * 110f, 96f,
                        x * 88f, 88f, x * 86f, 128f, x * 68f, 112f, x * 58f, 142f, x * 34f, 122f), metal, metalDark, 8f, 142f)
                    fill(canvas, poly(x * 40f, 82f, x * 64f, 48f, x * 98f, 28f, x * 90f, 56f, x * 96f, 80f,
                        x * 80f, 76f, x * 76f, 108f, x * 62f, 96f, x * 54f, 122f, x * 40f, 108f), main, dark, 28f, 122f)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f; p.color = metal
                    for (end in arrayOf(floatArrayOf(96f, 80f), floatArrayOf(76f, 108f), floatArrayOf(54f, 122f)))
                        canvas.drawLine(x * 40f, 82f, x * end[0], end[1], p)
                    // القرون
                    fill(canvas, poly(x * 14f, 56f, x * 30f, 34f, x * 44f, 2f, x * 46f, 36f, x * 34f, 66f), Color.WHITE, metalDark, 2f, 66f)
                    // أشواك الخد
                    fill(canvas, poly(x * 32f, 88f, x * 60f, 78f, x * 44f, 100f, x * 54f, 116f, x * 28f, 112f), metal, metalDark, 78f, 116f)
                }
                // الرأس
                fill(canvas, poly(0f, 34f, 16f, 52f, 38f, 66f, 34f, 104f, 20f, 122f, 19f, 150f, 0f, 166f,
                    -19f, 150f, -20f, 122f, -34f, 104f, -38f, 66f, -16f, 52f), metal, metalDark, 34f, 166f)
                fill(canvas, poly(0f, 46f, 14f, 68f, 8f, 118f, 10f, 140f, 0f, 150f, -10f, 140f, -8f, 118f, -14f, 68f), main, dark, 46f, 150f)
                // الجوهرة
                fill(canvas, poly(0f, 54f, 9f, 68f, 0f, 82f, -9f, 68f), Color.WHITE, main, 54f, 82f)
                for (x in floatArrayOf(-1f, 1f)) {
                    p.style = Paint.Style.FILL; p.color = 0xffff3b2f.toInt()
                    p.setShadowLayer(7f, 0f, 0f, 0xffff6a00.toInt())
                    canvas.drawPath(poly(x * 11f, 92f, x * 30f, 81f, x * 26f, 93f, x * 15f, 98f), p)
                    p.clearShadowLayer(); p.color = dark
                    canvas.drawPath(poly(x * 4f, 134f, x * 13f, 130f, x * 10f, 139f), p)
                    p.color = Color.WHITE
                    canvas.drawPath(poly(x * 16f, 147f, x * 9f, 152f, x * 11f, 170f), p)
                }
            }

            // شريط اسم المستوى
            fill(canvas, poly(-52f, 172f, 52f, 172f, 42f, 187f, 52f, 202f, -52f, 202f, -42f, 187f), main, dark, 172f, 202f)
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 19f; p.color = Color.WHITE
            canvas.drawText("SVIP$level", 0f, 194f, p)
            canvas.restore()
        }
    }

    /** أيقونة داخل حلقة على شكل تنين يلتف حول رمز الميزة */
    private class IconView(context: android.content.Context, val kind: Int, val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(c: Canvas) {
            p.color = color
            drawDragon(c)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f
            val s = width * .48f / 24f
            c.save()
            c.translate((width - 24 * s) / 2, (height - 24 * s) / 2)
            c.scale(s, s)
            drawSymbol(c)
            c.restore()
        }

        private fun drawDragon(c: Canvas) {
            c.save()
            c.scale(width / 62f, height / 62f)
            c.translate(31f, 31.5f)
            // الجسم: يبدأ عريضاً عند الرأس ويدق حتى الذيل
            p.style = Paint.Style.STROKE
            val oval = android.graphics.RectF(-22f, -22f, 22f, 22f)
            for (n in 0 until 30) {
                p.strokeWidth = 3.6f - n * .1f
                c.drawArc(oval, -76f + n * 10f, 10.5f, false, p)
            }
            // أشواك الظهر
            p.style = Paint.Style.FILL
            for (n in 1..9) {
                val size = 3.8f - n * .26f
                c.save()
                c.rotate(-76f + n * 27f)
                c.drawPath(Path().apply {
                    moveTo(22.6f, -2.2f); lineTo(23f + size, 1.4f); lineTo(22.6f, 1.8f); close()
                }, p)
                c.restore()
            }
            // طرف الذيل
            c.save()
            c.rotate(224f)
            c.drawPath(Path().apply {
                moveTo(22f, -1f); lineTo(25f, 3f); lineTo(22f, 8f); lineTo(19f, 3f); close()
            }, p)
            c.restore()
            // الرأس في الأعلى
            c.rotate(-80f)
            c.translate(22f, 0f)
            c.rotate(-90f)
            c.scale(1f, -1f)
            c.drawPath(Path().apply {
                moveTo(-4f, -2f); lineTo(-10f, -6.5f); lineTo(-1f, -4f); lineTo(-4f, -8f); lineTo(3f, -3.6f)
                lineTo(10f, -1f); lineTo(9.5f, .6f); lineTo(2.5f, .8f); lineTo(8f, 3.6f); lineTo(1f, 4f)
                lineTo(-4f, 2f); close()
            }, p)
            p.color = 0xff2a2e3b.toInt()
            c.drawCircle(2f, -1.7f, 1f, p)
            p.color = color
            c.restore()
        }

        private fun drawSymbol(c: Canvas) {
            fun path(vararg v: Float, close: Boolean = false) {
                val q = Path(); q.moveTo(v[0], v[1])
                for (i in 2 until v.size step 2) q.lineTo(v[i], v[i + 1])
                if (close) q.close()
                c.drawPath(q, p)
            }
            fun circle(x: Float, y: Float, r: Float) = c.drawCircle(x, y, r, p)
            fun rect(l: Float, t: Float, r: Float, b: Float) = c.drawRoundRect(l, t, r, b, 3f, 3f, p)
            fun arc(l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) =
                c.drawArc(android.graphics.RectF(l, t, r, b), start, sweep, false, p)
            fun label(value: String, x: Float, y: Float, size: Float) {
                p.style = Paint.Style.FILL; p.textSize = size; p.textAlign = Paint.Align.CENTER
                p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                c.drawText(value, x, y, p)
                p.style = Paint.Style.STROKE
            }
            fun crown(x: Float, y: Float) = path(x - 4f, y, x - 5f, y - 5f, x - 2f, y - 3f, x, y - 6f,
                x + 2f, y - 3f, x + 5f, y - 5f, x + 4f, y, close = true)
            fun person(x: Float) { circle(x, 7f, 4.5f); arc(x - 8f, 14f, x + 8f, 29f, 180f, 180f) }
            when (kind) {
                0 -> { circle(9f, 15f, 7f); crown(9f, 7f); path(10f, 11f, 7f, 15.5f, 11f, 15.5f, 8f, 19.5f)
                    path(15f, 11f, 23f, 11f); path(18f, 15f, 24f, 15f); path(16f, 19f, 21f, 19f) }
                1 -> { circle(12f, 15f, 8.5f); crown(12f, 6f); circle(12f, 12.5f, 2.5f); arc(8f, 16f, 16f, 23f, 180f, 180f) }
                2 -> { c.drawRoundRect(0f, 5f, 24f, 19f, 7f, 7f, p); label("SVIP", 12f, 15.2f, 8f) }
                3 -> { person(10f); path(15f, 16f, 17.5f, 19f, 23f, 13f) }
                4 -> { person(10f); val h = Path(); h.moveTo(19f, 21f); h.cubicTo(11f, 16f, 16f, 10f, 19f, 14f)
                    h.cubicTo(22f, 10f, 27f, 16f, 19f, 21f); c.drawPath(h, p) }
                5 -> { path(1f, 17f, 1f, 12f, 5f, 11f, 8f, 5f, 17f, 5f, 20f, 11f, 23f, 12f, 23f, 17f, 20f, 17f)
                    path(9f, 17f, 15f, 17f); path(5f, 11f, 20f, 11f); circle(6.5f, 17.5f, 2.5f); circle(17.5f, 17.5f, 2.5f) }
                7 -> { c.drawRoundRect(1f, 7f, 23f, 17f, 5f, 5f, p); path(9f, 17f, 12f, 20f, 15f, 17f); path(6f, 10.5f, 18f, 10.5f); path(9f, 13.5f, 15f, 13.5f) }
                8 -> { rect(1f, 6f, 23f, 20f); crown(17.5f, 8f); path(5f, 11f, 11f, 11f); path(5f, 15f, 14f, 15f) }
                11 -> { c.save(); c.rotate(-14f, 14f, 12f); rect(9f, 4f, 20f, 20f); path(9f, 15f, 20f, 15f); c.restore()
                    path(4f, 8f, 3f, 16f); path(1f, 11f, 1f, 14f) }
                12 -> { circle(11f, 11f, 9f); path(4.5f, 17f, 3f, 22f, 8f, 19.5f); circle(17.5f, 17.5f, 4.5f); path(14.5f, 14.5f, 20.5f, 20.5f) }
                15 -> { path(3f, 21f, 3f, 9f, 12f, 2f, 21f, 9f, 21f, 12f); path(3f, 21f, 12f, 21f); circle(11f, 10f, 2.5f)
                    arc(6.5f, 14f, 15.5f, 23f, 180f, 180f); circle(18f, 18f, 4.5f); path(15f, 15f, 21f, 21f) }
                16 -> { p.style = Paint.Style.FILL; val m = Path(); m.fillType = Path.FillType.EVEN_ODD
                    m.moveTo(0f, 8f); m.cubicTo(6f, 4f, 9f, 8f, 12f, 8f); m.cubicTo(15f, 8f, 18f, 4f, 24f, 8f)
                    m.cubicTo(24f, 21f, 15f, 19f, 12f, 14f); m.cubicTo(9f, 19f, 0f, 21f, 0f, 8f); m.close()
                    m.addOval(android.graphics.RectF(4f, 9f, 10f, 13f), Path.Direction.CW)
                    m.addOval(android.graphics.RectF(14f, 9f, 20f, 13f), Path.Direction.CW)
                    c.drawPath(m, p); p.style = Paint.Style.STROKE }
                17 -> { c.drawRoundRect(1f, 6f, 17f, 18f, 6f, 6f, p); label("T", 8f, 15.5f, 9f)
                    path(14f, 9f, 23f, 9f); path(15f, 12f, 21f, 12f); path(14f, 15f, 23f, 15f) }
                18 -> { path(12f, 1f, 21f, 4f, 20f, 15f, 12f, 23f, 4f, 15f, 3f, 4f, close = true); rect(8f, 11f, 16f, 17f); arc(9f, 6f, 15f, 15f, 180f, 180f) }
                19 -> { rect(2f, 7f, 22f, 12f); rect(4f, 12f, 20f, 22f); path(12f, 7f, 12f, 22f); circle(9f, 4.5f, 2.5f); circle(15f, 4.5f, 2.5f) }
                20 -> { val e = Path(); e.moveTo(1f, 12f); e.quadTo(12f, 1f, 23f, 12f); e.quadTo(12f, 23f, 1f, 12f); c.drawPath(e, p); circle(12f, 12f, 3f); path(3f, 3f, 21f, 21f) }
                21 -> { path(10f, 3f, 20f, 3f, 20f, 15f, 14f, 21f, 4f, 21f, 4f, 10f); path(14f, 21f, 14f, 15f, 20f, 15f)
                    path(8f, 11f, 16f, 11f); path(8f, 15f, 11f, 15f); path(2f, 1f, 7f, 6f); path(7f, 1f, 2f, 6f) }
                22 -> { circle(10f, 7f, 4.5f); arc(2f, 14f, 18f, 29f, 180f, 120f); path(13f, 22f, 14f, 18f, 20f, 12f, 23f, 15f, 17f, 21f, close = true) }
                23 -> { c.drawRoundRect(0f, 5f, 24f, 19f, 7f, 7f, p); label("ID", 12f, 15.5f, 10f) }
                24 -> { circle(12f, 12f, 11f); circle(12f, 9f, 3.5f); arc(5f, 14f, 19f, 26f, 205f, 130f) }
                25 -> { path(14f, 7f, 14f, 3f, 3f, 3f, 3f, 21f, 14f, 21f, 14f, 17f); path(9f, 12f, 22f, 12f); path(18f, 8f, 22f, 12f, 18f, 16f) }
                26 -> { circle(12f, 12f, 11f); circle(8.5f, 9f, .7f); circle(15.5f, 9f, .7f); arc(7f, 8f, 17f, 18f, 30f, 120f) }
                27 -> { rect(2f, 4f, 21f, 21f); circle(8f, 10f, 2f); path(2f, 19f, 8f, 14f, 12f, 17f, 16f, 13f, 21f, 17f)
                    path(19f, 1f, 20f, 4f, 23f, 4f, 21f, 6f, 22f, 9f, 19f, 7f, 16f, 9f, 17f, 6f, 15f, 4f, 18f, 4f, close = true) }
                28 -> { rect(5f, 11f, 19f, 22f); arc(8f, 2f, 16f, 13f, 180f, 180f); path(8f, 8f, 8f, 11f) }
                29 -> { path(2f, 19f, 9f, 11f, 13f, 14f, 22f, 4f); path(15f, 4f, 22f, 4f, 22f, 11f) }
                30 -> { rect(2f, 10f, 22f, 22f); crown(12f, 7f); path(6f, 14.5f, 15f, 14.5f); path(6f, 18f, 12f, 18f) }
                31 -> { rect(2f, 4f, 22f, 20f); circle(8f, 10f, 2f); arc(5f, 13f, 11f, 20f, 180f, 180f); path(14f, 9f, 19f, 9f); path(14f, 13f, 19f, 13f); path(14f, 17f, 17f, 17f) }
                32 -> { rect(2f, 4f, 21f, 19f); path(6f, 9f, 14f, 9f); path(6f, 13f, 11f, 13f)
                    path(18f, 13f, 19.5f, 16f, 23f, 16.5f, 20.5f, 19f, 21f, 22.5f, 18f, 21f, 15f, 22.5f, 15.5f, 19f, 13f, 16.5f, 16.5f, 16f, close = true) }
                33 -> { path(2f, 18f, 2f, 12f, 5f, 4f, 17f, 4f, 20f, 12f, 12f, 12f); path(2f, 12f, 12f, 12f); path(2f, 18f, 12f, 18f); path(5f, 18f, 5f, 21f)
                    circle(18f, 18f, 4.5f); path(15f, 15f, 21f, 21f) }
                else -> circle(12f, 12f, 8f)
            }
        }
    }
}