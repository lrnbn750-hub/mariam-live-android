package com.mariam.live

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class FamilyActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val green = Color.rgb(37, 166, 112)
    private val ink = Color.rgb(35, 45, 39)
    private val muted = Color.rgb(125, 132, 140)
    private lateinit var body: LinearLayout
    private var myFamily: JSONObject? = null
    private var familyMembers = JSONArray()
    private var canCreate = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun text(value: String, size: Float, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun actionButton(value: String, primary: Boolean = true) =
        TextView(this).apply {
            text = value
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else green)
            background = shape(if (primary) green else Color.rgb(232, 247, 239), 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
        }
    private fun gap(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }
    private fun token(): String? = getSharedPreferences("MariamLive", MODE_PRIVATE)
        .getString("token", null)

    private fun call(path: String, method: String = "GET", payload: JSONObject = JSONObject(),
                     callback: (AuthApi.Result?) -> Unit) {
        executor.execute {
            val result = try {
                val t = token() ?: throw IllegalStateException("يرجى تسجيل الدخول من جديد")
                when (method) {
                    "POST" -> AuthApi.post(path, payload, t)
                    else -> AuthApi.get(path, t)
                }
            } catch (e: Exception) {
                AuthApi.Result(0, JSONObject().put("error", e.message ?: "تعذر الاتصال"))
            }
            runOnUiThread { callback(result) }
        }
    }
    private fun message(result: AuthApi.Result?): String {
        val json = result?.body ?: return "تعذر الاتصال بالخادم"
        return json.optString("message").takeIf { it.isNotBlank() && it != "null" }
            ?: json.optString("error").takeIf { it.isNotBlank() && it != "null" }
            ?: "تم تنفيذ الطلب"
    }
    private fun familyObject(json: JSONObject?): JSONObject? {
        if (json == null) return null
        val direct = json.optJSONObject("family") ?: json.optJSONObject("my_family")
        if (direct != null) return direct
        val data = json.optJSONObject("data")
        return data?.optJSONObject("family")
            ?: data?.takeIf { it.has("id") && it.has("name") }
            ?: json.takeIf { it.has("id") && it.has("name") }
    }

    private fun refresh() {
        body.removeAllViews()
        body.addView(text("جارٍ تحميل بيانات العائلة...", 14f, muted))
        call("/api/families/me") { mine ->
            myFamily = if (mine != null && mine.status in 200..299) familyObject(mine.body) else null
            familyMembers = if (mine != null && mine.status in 200..299)
                mine.body?.optJSONArray("members")
                    ?: mine.body?.optJSONObject("data")?.optJSONArray("members")
                    ?: JSONArray()
                else JSONArray()
            call("/api/families") { listing ->
                if (listing == null || listing.status !in 200..299) {
                    body.removeAllViews()
                    body.addView(text("تعذر تحميل العوائل: " + message(listing), 14f, muted))
                    gap(body, 12)
                    body.addView(actionButton("إعادة المحاولة").apply { setOnClickListener { refresh() } })
                    return@call
                }
                val json = listing.body
                val eligibility = json.optJSONObject("eligibility")
                canCreate = json.optBoolean("can_create",
                    eligibility?.optBoolean("can_create", false) ?: false) &&
                    !(eligibility?.optBoolean("already_created_family", false) ?: false)
                val rows = json.optJSONArray("families")
                    ?: json.optJSONObject("data")?.optJSONArray("families")
                    ?: JSONArray()
                render(rows)
            }
        }
    }

    // ======== تصميم قائمة العوائل (لمن ليس في عائلة) ========
    private val gold = Color.rgb(226, 167, 86)
    private val imageExecutor = Executors.newFixedThreadPool(3)
    private var sortBattle = false
    private var searchQuery = ""
    private var allRows = JSONArray()
    private var podiumBox: LinearLayout? = null
    private var listBox: LinearLayout? = null

    private fun fmt(n: Long): String = when {
        n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1_000.0)
        else -> n.toString()
    }
    private fun scoreOf(f: JSONObject): Long =
        if (sortBattle) f.optLong("battle_points", f.optLong("points", 0)) else f.optLong("points", 0)

    private fun rightText(value: String, size: Float, color: Int = ink, bold: Boolean = false) =
        text(value, size, color, bold).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }

    private inner class HexView(ctx: android.content.Context, private val strokeColor: Int) : View(ctx) {
        var bitmap: android.graphics.Bitmap? = null
            set(v) { field = v; invalidate() }
        var letter: String = "♛"
        private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 20, 20) }
        private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; color = strokeColor; strokeWidth = dp(2).toFloat()
        }
        private val txt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = gold; textAlign = android.graphics.Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        override fun onDraw(c: android.graphics.Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val s = line.strokeWidth
            val p = android.graphics.Path().apply {
                moveTo(w / 2, s); lineTo(w - s, h * 0.25f); lineTo(w - s, h * 0.75f)
                lineTo(w / 2, h - s); lineTo(s, h * 0.75f); lineTo(s, h * 0.25f); close()
            }
            c.drawPath(p, fill)
            val b = bitmap
            if (b != null) {
                c.save(); c.clipPath(p)
                c.drawBitmap(b, null, android.graphics.RectF(0f, 0f, w, h), null)
                c.restore()
            } else {
                txt.textSize = h * 0.4f
                c.drawText(letter, w / 2, h / 2 + txt.textSize / 3, txt)
            }
            c.drawPath(p, line)
        }
    }

    // لافتة بجناحين لأفضل 3 عوائل
    private inner class BannerView(
        ctx: android.content.Context,
        private val topColor: Int, private val bottomColor: Int,
        private val edgeColor: Int, private val wingColor: Int,
        private val ribbon: Boolean
    ) : LinearLayout(ctx) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setWillNotDraw(false)
            setPadding(dp(20), dp(6), dp(20), dp(34))
        }
        override fun onDraw(c: android.graphics.Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val inset = dp(15).toFloat(); val l = inset; val r = w - inset
            val t0 = dp(26).toFloat(); val pt = dp(28).toFloat()
            // الجناحان
            fun wing() {
                val path = android.graphics.Path().apply {
                    moveTo(l + dp(4), t0 + dp(10))
                    quadTo(dp(2).toFloat(), t0 - dp(4), 0f, t0 - dp(20))
                    quadTo(dp(2).toFloat(), t0 + dp(14), dp(5).toFloat(), t0 + dp(22))
                    quadTo(dp(1).toFloat(), t0 + dp(30), dp(7).toFloat(), t0 + dp(42))
                    quadTo(dp(4).toFloat(), t0 + dp(50), l, t0 + dp(54))
                    close()
                }
                p.style = android.graphics.Paint.Style.FILL
                p.shader = android.graphics.LinearGradient(0f, t0 - dp(20), 0f, t0 + dp(54),
                    Color.WHITE, wingColor, android.graphics.Shader.TileMode.CLAMP)
                c.drawPath(path, p); p.shader = null
                p.style = android.graphics.Paint.Style.STROKE; p.color = edgeColor; p.strokeWidth = dp(1).toFloat()
                c.drawPath(path, p)
            }
            wing()
            c.save(); c.scale(-1f, 1f, w / 2, 0f); wing(); c.restore()
            // اللافتة
            fun banner(inl: Float): android.graphics.Path = android.graphics.Path().apply {
                moveTo(l + inl, t0 + inl); lineTo(r - inl, t0 + inl)
                lineTo(r - inl, h - pt - inl); lineTo(w / 2, h - inl * 1.5f)
                lineTo(l + inl, h - pt - inl); close()
            }
            p.style = android.graphics.Paint.Style.FILL
            p.shader = android.graphics.LinearGradient(0f, t0, 0f, h, topColor, bottomColor,
                android.graphics.Shader.TileMode.CLAMP)
            c.drawPath(banner(0f), p); p.shader = null
            if (ribbon) {
                p.color = Color.rgb(170, 30, 40)
                val y0 = h - pt - dp(16)
                for (side in 0..1) {
                    val x = if (side == 0) l - dp(2) else r + dp(2)
                    val d = if (side == 0) 1 else -1
                    val rp = android.graphics.Path().apply {
                        moveTo(x, y0); lineTo(x + d * dp(14), y0)
                        lineTo(x + d * dp(14), y0 + dp(24)); lineTo(x + d * dp(7), y0 + dp(18))
                        lineTo(x, y0 + dp(24)); close()
                    }
                    c.drawPath(rp, p)
                }
            }
            p.style = android.graphics.Paint.Style.STROKE
            p.color = edgeColor; p.strokeWidth = dp(1).toFloat()
            c.drawPath(banner(0f), p)
            p.alpha = 150
            c.drawPath(banner(dp(5).toFloat()), p)
            p.alpha = 255
        }
    }

    private fun hexAvatar(f: JSONObject, size: Int, stroke: Int): HexView {
        val v = HexView(this, stroke)
        val name = f.optString("name", "")
        if (name.isNotBlank()) v.letter = name.take(1)
        val url = listOf("avatar", "logo", "image", "avatar_url").map { f.optString(it) }
            .firstOrNull { it.startsWith("http") }
        if (url != null) imageExecutor.execute {
            try {
                val bmp = android.graphics.BitmapFactory.decodeStream(java.net.URL(url).openStream())
                runOnUiThread { v.bitmap = bmp }
            } catch (_: Exception) {}
        }
        v.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        return v
    }

    private fun joinFamily(f: JSONObject, button: View) {
        val id = f.optLong("id", f.optLong("family_id", 0))
        if (id <= 0) {
            Toast.makeText(this, "معرّف العائلة غير صالح", Toast.LENGTH_SHORT).show(); return
        }
        button.isEnabled = false
        call("/api/families/" + id + "/requests", "POST") { result ->
            Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
            button.isEnabled = true
            if (result != null && result.status in 200..299) refresh()
        }
    }

    private fun sortedFamilies(): List<JSONObject> {
        val list = ArrayList<JSONObject>()
        for (i in 0 until allRows.length()) allRows.optJSONObject(i)?.let { list.add(it) }
        list.sortByDescending { scoreOf(it) }
        return list
    }

    private fun podiumCard(f: JSONObject, rank: Int): View {
        val card = when (rank) {
            1 -> BannerView(this, Color.rgb(247, 224, 150), Color.rgb(196, 158, 60),
                Color.rgb(255, 238, 180), Color.rgb(240, 200, 90), true)
            2 -> BannerView(this, Color.rgb(165, 205, 255), Color.rgb(90, 130, 235),
                Color.rgb(205, 228, 255), Color.rgb(160, 205, 255), false)
            else -> BannerView(this, Color.rgb(228, 154, 110), Color.rgb(172, 98, 62),
                Color.rgb(245, 195, 155), Color.rgb(240, 190, 150), false)
        }
        card.addView(hexAvatar(f, if (rank == 1) 70 else 60, Color.rgb(255, 224, 130)))
        gap(card, 4)
        card.addView(text("TOP$rank", 13f, Color.WHITE, true).apply { gravity = Gravity.CENTER })
        card.addView(text(f.optString("name", "عائلة"), 12f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        card.addView(text("🔥 " + fmt(scoreOf(f)), 11f, Color.WHITE).apply { gravity = Gravity.CENTER })
        gap(card, 6)
        card.addView(TextView(this).apply {
            text = "+"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.rgb(120, 120, 120))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(210, 255, 255, 255)) }
            setOnClickListener { joinFamily(f, this) }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        return card
    }

    private fun familyRow(f: JSONObject, rank: Int): View {
        // من اليسار لليمين: زر الانضمام | المعلومات | الشعار | الترتيب
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(0, dp(10), 0, dp(10))
        }
        row.addView(actionButton("انضم  ＋").apply {
            background = shape(gold, 22)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener { joinFamily(f, this) }
        })
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
        }
        info.addView(rightText(f.optString("name", "عائلة"), 15f, ink, true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val count = f.optInt("members_count", f.optInt("member_count", 0))
        val max = f.optInt("max_members", f.optInt("capacity", 0))
        info.addView(rightText("عضو: " + count + (if (max > 0) "/$max" else ""), 13f, muted))
        info.addView(rightText("إجمالي نقاط النزال: " + fmt(scoreOf(f)), 12f, muted))
        row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(hexAvatar(f, 62, gold))
        row.addView(text(rank.toString(), 16f, muted).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(30), -2))
        return row
    }

    private fun refreshLists() {
        val podium = podiumBox ?: return
        val list = listBox ?: return
        podium.removeAllViews(); list.removeAllViews()
        val sorted = sortedFamilies()
        if (sorted.isEmpty()) {
            list.addView(rightText("لا توجد عوائل متاحة حالياً", 14f, muted)); return
        }
        // من اليسار لليمين: TOP3 ثم TOP1 ثم TOP2 (دائماً ثلاث خانات بعرض متساوٍ)
        for (idx in listOf(2, 0, 1)) {
            val lp = LinearLayout.LayoutParams(0, -2, 1f).apply { gravity = Gravity.CENTER_VERTICAL }
            if (idx < sorted.size) podium.addView(podiumCard(sorted[idx], idx + 1), lp)
            else podium.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val q = searchQuery.trim().lowercase()
        for (i in 3 until sorted.size) {
            val f = sorted[i]
            if (q.isNotEmpty() && !f.optString("name").lowercase().contains(q) &&
                !f.optString("family_code").lowercase().contains(q)) continue
            list.addView(familyRow(f, i + 1))
            list.addView(View(this).apply { setBackgroundColor(Color.rgb(238, 238, 238)) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun tab(label: String, selected: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        setTextColor(if (selected) Color.WHITE else muted)
        background = shape(if (selected) gold else Color.rgb(240, 242, 245), 22)
        setPadding(dp(20), dp(10), dp(20), dp(10))
        setOnClickListener { onClick() }
    }

    private fun render(rows: JSONArray) {
        body.removeAllViews()
        val mine = myFamily
        if (mine != null) { renderMine(mine); return }
        allRows = rows

        // الصف الأول: البحث (يسار) + العنوان + الشريط البرتقالي (يمين)
        val titleRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val search = EditText(this).apply {
            hint = "بحث عن عائلة"; textSize = 14f; maxLines = 1; setSingleLine(true)
            setHintTextColor(muted); setTextColor(ink)
            background = null
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            val ic = resources.getDrawable(android.R.drawable.ic_menu_search, null).mutate()
            ic.setTint(muted)
            setCompoundDrawablesWithIntrinsicBounds(null, null, ic, null)
            compoundDrawablePadding = dp(6)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) {
                    searchQuery = s?.toString() ?: ""; refreshLists()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        titleRow.addView(search, LinearLayout.LayoutParams(0, dp(44), 1f))
        titleRow.addView(text("قائمة العائلة", 21f, ink, true).apply { setPadding(dp(8), 0, dp(8), 0) })
        titleRow.addView(View(this).apply { background = shape(gold, 3) }, LinearLayout.LayoutParams(dp(4), dp(24)))
        body.addView(titleRow)
        gap(body, 12)

        // التبويبات: «هيبة العائلة» أقصى اليمين
        val tabs = LinearLayout(this).apply {
            gravity = Gravity.END
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        fun rebuildTabs() {
            tabs.removeAllViews()
            tabs.addView(tab("ترتيب النزال", sortBattle) { sortBattle = true; rebuildTabs(); refreshLists() })
            tabs.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
            tabs.addView(tab("هيبة العائلة", !sortBattle) { sortBattle = false; rebuildTabs(); refreshLists() })
        }
        rebuildTabs()
        body.addView(tabs, LinearLayout.LayoutParams(-1, -2))
        gap(body, 14)

        if (canCreate) {
            val create = actionButton("＋ إنشاء عائلة").apply { background = shape(gold, 12) }
            body.addView(create, LinearLayout.LayoutParams(-1, dp(46)))
            create.setOnClickListener { createDialog() }
            gap(body, 14)
        }

        // المنصّة
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = shape(Color.rgb(253, 247, 238), 20)
            setPadding(dp(8), dp(10), dp(8), dp(14))
        }
        outer.addView(text("‹ المزيد", 12f, muted).apply { setPadding(dp(8), 0, 0, dp(4)) })
        val podium = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        podiumBox = podium
        outer.addView(podium, LinearLayout.LayoutParams(-1, -2))
        body.addView(outer, LinearLayout.LayoutParams(-1, -2))
        gap(body, 8)

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        listBox = list
        body.addView(list, LinearLayout.LayoutParams(-1, -2))
        refreshLists()
    }

    private fun promptPublicId(title: String, hint: String, onSubmit: (String) -> Unit) {
        val field = EditText(this).apply { this.hint = hint; maxLines = 1 }
        AlertDialog.Builder(this).setTitle(title).setView(field)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("متابعة") { _, _ ->
                val value = field.text.toString().trim()
                if (value.isNotBlank()) onSubmit(value)
                else Toast.makeText(this, "أدخل ID المستخدم", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun postFamilyAction(path: String, payload: JSONObject, successRefresh: Boolean = true) {
        call(path, "POST", payload) { result ->
            Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
            if (result != null && result.status in 200..299 && successRefresh) refresh()
        }
    }

    private fun showJoinRequests(familyId: Long) {
        call("/api/families/" + familyId + "/requests") { result ->
            if (result == null || result.status !in 200..299) {
                Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                return@call
            }
            val requests = result.body?.optJSONArray("requests") ?: JSONArray()
            if (requests.length() == 0) {
                AlertDialog.Builder(this).setTitle("طلبات الانضمام")
                    .setMessage("لا توجد طلبات معلقة حالياً").setPositiveButton("حسناً", null).show()
                return@call
            }
            val labels = Array(requests.length()) { i ->
                val r = requests.optJSONObject(i) ?: JSONObject()
                r.optString("display_name").ifBlank {
                    r.optString("username").ifBlank { r.optString("public_id", "مستخدم") }
                } + "  •  " + r.optString("public_id")
            }
            AlertDialog.Builder(this).setTitle("طلبات الانضمام")
                .setItems(labels) { _, which ->
                    val request = requests.optJSONObject(which) ?: return@setItems
                    val requestId = request.optLong("id")
                    AlertDialog.Builder(this).setTitle(labels[which])
                        .setItems(arrayOf("قبول الطلب", "رفض الطلب")) { _, action ->
                            postFamilyAction("/api/families/requests/" + requestId + "/respond",
                                JSONObject().put("action", if (action == 0) "approve" else "reject"))
                        }.setNegativeButton("إلغاء", null).show()
                }.setPositiveButton("إغلاق", null).show()
        }
    }

    private fun renderMine(f: JSONObject) {
        body.addView(text("عائلتي", 25f, ink, true))
        gap(body, 14)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(Color.WHITE, 18)
            setPadding(dp(17), dp(17), dp(17), dp(17))
        }
        card.addView(text("♛  " + f.optString("name", "عائلتي"), 21f, ink, true))
        gap(card, 8)
        card.addView(text("المستوى: " + f.optInt("level", 1), 14f, muted))
        card.addView(text("النقاط: " + f.optLong("points", 0), 14f, muted))
        val code = f.optString("family_code")
        if (code.isNotBlank()) card.addView(text("رمز العائلة: " + code, 14f, muted))
        body.addView(card, LinearLayout.LayoutParams(-1, -2))
        gap(body, 17)
        body.addView(text("أعضاء العائلة", 18f, ink, true))
        gap(body, 8)
        val familyId = f.optLong("id")
        val myRole = f.optString("role")
        val isOwner = myRole == "owner"
        val isManager = isOwner || myRole == "deputy"
        val members = f.optJSONArray("members")
            ?: f.optJSONObject("data")?.optJSONArray("members")
            ?: familyMembers
        if (members.length() == 0) {
            body.addView(text("تفاصيل الأعضاء غير موجودة في استجابة الخادم", 12f, muted))
        } else {
            for (i in 0 until members.length()) {
                val m = members.optJSONObject(i) ?: continue
                val targetRole = m.optString("role")
                val roleLabel = when (targetRole) {
                    "owner" -> "القائد"
                    "deputy" -> "نائب"
                    else -> "عضو"
                }
                val name = m.optString("display_name",
                    m.optString("username", m.optString("public_id", "عضو")))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(text("• " + name + " — " + roleLabel, 14f, ink),
                    LinearLayout.LayoutParams(0, dp(44), 1f))
                val publicId = m.optString("public_id")
                val canRemoveTarget = isManager && targetRole != "owner" &&
                    (isOwner || targetRole == "member") && publicId.isNotBlank()
                if (canRemoveTarget) {
                    val remove = actionButton("إزالة", false).apply {
                        textSize = 12f
                        setPadding(dp(12), dp(7), dp(12), dp(7))
                        setTextColor(Color.rgb(190, 45, 60))
                        background = shape(Color.rgb(255, 235, 238), 9)
                    }
                    remove.setOnClickListener {
                        AlertDialog.Builder(this@FamilyActivity)
                            .setTitle("إزالة عضو")
                            .setMessage("هل تريد إزالة " + name + " من العائلة؟")
                            .setNegativeButton("إلغاء", null)
                            .setPositiveButton("إزالة") { _, _ ->
                                postFamilyAction(
                                    "/api/families/" + familyId + "/members/remove",
                                    JSONObject().put("public_id", publicId)
                                )
                            }.show()
                    }
                    row.addView(remove)
                }
                body.addView(row)
                gap(body, 5)
            }
        }
        if (isManager && familyId > 0) {
            gap(body, 14)
            val requestsButton = actionButton("طلبات الانضمام", false)
            body.addView(requestsButton, LinearLayout.LayoutParams(-1, dp(44)))
            requestsButton.setOnClickListener { showJoinRequests(familyId) }
        }
        if (isOwner && familyId > 0) {
            gap(body, 8)
            val deputyButton = actionButton("إدارة النواب", false)
            body.addView(deputyButton, LinearLayout.LayoutParams(-1, dp(44)))
            deputyButton.setOnClickListener {
                AlertDialog.Builder(this).setTitle("إدارة النواب")
                    .setItems(arrayOf("تعيين نائب", "عزل نائب")) { _, which ->
                        promptPublicId(if (which == 0) "تعيين نائب" else "عزل نائب", "Public ID") { publicId ->
                            postFamilyAction("/api/families/" + familyId + "/deputies",
                                JSONObject().put("public_id", publicId)
                                    .put("action", if (which == 0) "appoint" else "remove"))
                        }
                    }.setNegativeButton("إلغاء", null).show()
            }
            gap(body, 8)
            val transferButton = actionButton("نقل قيادة العائلة", false)
            body.addView(transferButton, LinearLayout.LayoutParams(-1, dp(44)))
            transferButton.setOnClickListener {
                promptPublicId("نقل القيادة إلى نائب", "Public ID للنائب") { publicId ->
                    AlertDialog.Builder(this).setTitle("تأكيد نقل القيادة")
                        .setMessage("بعد النقل ستصبح عضواً عادياً ولن تعود قائداً.")
                        .setNegativeButton("إلغاء", null)
                        .setPositiveButton("نقل القيادة") { _, _ ->
                            postFamilyAction("/api/families/" + familyId + "/transfer-leadership",
                                JSONObject().put("public_id", publicId))
                        }.show()
                }
            }
        }
        gap(body, 18)
        val refreshButton = actionButton("تحديث البيانات", false)
        body.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(46)))
        refreshButton.setOnClickListener { refresh() }
        gap(body, 10)
        val leave = actionButton("مغادرة العائلة", false).apply {
            setTextColor(Color.rgb(190, 45, 60))
            background = shape(Color.rgb(255, 235, 238), 12)
        }
        body.addView(leave, LinearLayout.LayoutParams(-1, dp(46)))
        leave.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("مغادرة العائلة")
                .setMessage("هل أنت متأكد من مغادرة العائلة؟ القائد يجب أن ينقل القيادة أولاً.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مغادرة") { _, _ ->
                    call("/api/families/leave", "POST") { result ->
                        Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                        if (result != null && result.status in 200..299) refresh()
                    }
                }.show()
        }
    }

    private fun createDialog() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val name = EditText(this).apply { hint = "اسم العائلة"; maxLines = 1 }
        val description = EditText(this).apply { hint = "وصف العائلة (اختياري)"; minLines = 2 }
        form.addView(name)
        form.addView(description)
        val dialog = AlertDialog.Builder(this).setTitle("إنشاء عائلة")
            .setView(form).setNegativeButton("إلغاء", null)
            .setPositiveButton("إنشاء", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = name.text.toString().trim()
                if (value.length !in 3..50) {
                    name.error = "اسم العائلة يجب أن يكون من 3 إلى 50 حرفاً"
                    return@setOnClickListener
                }
                val payload = JSONObject().put("name", value)
                    .put("description", description.text.toString().trim())
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                call("/api/families", "POST", payload) { result ->
                    Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                    if (result != null && result.status in 200..299) refresh()
                }
            }
        }
        dialog.show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(Color.rgb(248, 250, 248))
            // يمنع تداخل المحتوى مع شريط الحالة وأزرار النظام
            setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(16), dp(4), dp(16), dp(4))
            background = ColorDrawableCompat.white()
        }
        val back = text("›", 34f, ink, false).apply {
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(44)))
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(17), dp(15), dp(17), dp(26))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        root.requestApplyInsets()
        refresh()
    }

    override fun onDestroy() {
        executor.shutdown()
        imageExecutor.shutdown()
        super.onDestroy()
    }
}

private object ColorDrawableCompat {
    fun white(): android.graphics.drawable.ColorDrawable =
        android.graphics.drawable.ColorDrawable(Color.WHITE)
}

// Trigger the BAK LIVE Android CI build for this family feature branch.